//
// Created by maks on 06.01.2025.
//

#include "jvm_hooks.h"

#include <android/api-level.h>

#include <dlfcn.h>
#include <string.h>
#include <stdlib.h>

#define TAG __FILE_NAME__
#include <log.h>

#include <mojoexec.h>
#include <vulkan/vulkan.h>

// Vulkan frames never pass through the EGL swap of the window libraries, so they are counted here.
volatile unsigned long long mojo_vulkan_present_count = 0;

static PFN_vkGetInstanceProcAddr real_get_instance_proc_addr;
static PFN_vkGetDeviceProcAddr real_get_device_proc_addr;
static PFN_vkQueuePresentKHR real_queue_present;

static VKAPI_ATTR VkResult VKAPI_CALL counted_queue_present(VkQueue queue, const VkPresentInfoKHR *info) {
    VkResult result = real_queue_present(queue, info);
    if(result == VK_SUCCESS || result == VK_SUBOPTIMAL_KHR) {
        __atomic_fetch_add(&mojo_vulkan_present_count, 1, __ATOMIC_RELAXED);
    }
    return result;
}

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL hooked_get_instance_proc_addr(VkInstance instance, const char *name);
static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL hooked_get_device_proc_addr(VkDevice device, const char *name);

// Swaps the functions that lead to the present call for ours, everything else passes through
static void* wrap_vulkan_function(const char *name, void *function) {
    if(function == NULL || name == NULL) return function;
    if(strcmp(name, "vkQueuePresentKHR") == 0) {
        real_queue_present = (PFN_vkQueuePresentKHR) function;
        return (void*) counted_queue_present;
    }
    if(strcmp(name, "vkGetDeviceProcAddr") == 0) {
        real_get_device_proc_addr = (PFN_vkGetDeviceProcAddr) function;
        return (void*) hooked_get_device_proc_addr;
    }
    if(strcmp(name, "vkGetInstanceProcAddr") == 0) {
        real_get_instance_proc_addr = (PFN_vkGetInstanceProcAddr) function;
        return (void*) hooked_get_instance_proc_addr;
    }
    return function;
}

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL hooked_get_instance_proc_addr(VkInstance instance, const char *name) {
    void *function = (void*) real_get_instance_proc_addr(instance, name);
    return (PFN_vkVoidFunction) wrap_vulkan_function(name, function);
}

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL hooked_get_device_proc_addr(VkDevice device, const char *name) {
    void *function = (void*) real_get_device_proc_addr(device, name);
    return (PFN_vkVoidFunction) wrap_vulkan_function(name, function);
}

static jlong ndlsym_counted(__attribute__((unused)) JNIEnv *env,
                     __attribute__((unused)) jclass class,
                     jlong handle,
                     jlong name_ptr) {
    const char *name = (const char*) name_ptr;
    return (jlong) wrap_vulkan_function(name, dlsym((void*) handle, name));
}

/**
 * Basically a verbatim implementation of ndlopen(), found at
 * https://github.com/PojavLauncherTeam/lwjgl3/blob/3.3.1/modules/lwjgl/core/src/generated/c/linux/org_lwjgl_system_linux_DynamicLinkLoader.c#L11
 * but with our own additions for stuff like vulkanmod.
 */
static jlong ndlopen_bugfix(__attribute__((unused)) JNIEnv *env,
                     __attribute__((unused)) jclass class,
                     jlong filename_ptr,
                     jint jmode) {
    const char* filename = (const char*) filename_ptr;

    // Oveeride vulkan loading to let us load vulkan ourselves
    if(strstr(filename, "libvulkan.so") == filename) {
        printf("LWJGL linkerhook: replacing load for libvulkan.so with custom driver\n");
        return (jlong) mojoexec_acq_vulkan_handle();
    }
    // Load renderer using egl_acquire
    if(strstr(filename, "libGLMojo.so") == filename) {
        printf("LWJGL linkerhook: replacing OpenGL with renderspec driver\n");
        return (jlong) mojoexec_acq_egl_handle();
    }

    // This hook also serves the task of mitigating a bug: the idea is that since, on Android 10 and
    // earlier, the linker doesn't really do namespace nesting.
    // It is not a problem as most of the libraries are in the launcher path, but when you try to run
    // VulkanMod which loads shaderc outside of the default jni libs directory through this method,
    // it can't load it because the path is not in the allowed paths for the anonymous namesapce.
    // This method fixes the issue by being in libpojavexec, and thus being in the classloader namespace

    int mode = (int)jmode;
    return (jlong) dlopen(filename, mode);
}

/**
 * Install the LWJGL dlopen hook. This allows us to mitigate linker bugs and add custom library overrides.
 */
void installLwjglDlopenHook(JNIEnv *env) {
    LOGI("Installing LWJGL dlopen() hook");
    jclass dynamicLinkLoader = (*env)->FindClass(env, "org/lwjgl/system/linux/DynamicLinkLoader");
    if(dynamicLinkLoader == NULL) {
        LOGE("Failed to find the target class");
        (*env)->ExceptionClear(env);
        return;
    }
    JNINativeMethod ndlopenMethod[] = {
            {"ndlopen", "(JI)J", &ndlopen_bugfix}
    };
    if((*env)->RegisterNatives(env, dynamicLinkLoader, ndlopenMethod, 1) != 0) {
        LOGE("Failed to register the hooked method");
        (*env)->ExceptionClear(env);
    }
    JNINativeMethod ndlsymMethod[] = {
            {"ndlsym", "(JJ)J", &ndlsym_counted}
    };
    if((*env)->RegisterNatives(env, dynamicLinkLoader, ndlsymMethod, 1) != 0) {
        LOGE("Failed to register the dlsym hook, Vulkan frames will not be counted");
        (*env)->ExceptionClear(env);
    }
}