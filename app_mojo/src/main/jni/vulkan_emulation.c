//
// Native Vulkan extension emulation, part of the launcher. LWJGL resolves every Vulkan
// function through our dlsym hook, so we can stand between the game and the driver.
// Only what the driver lacks is emulated, otherwise calls go straight through.
// The list of emulated capabilities follows Vulkan Extension Emulator by muhibiscr1t1kal (MIT).
//
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <stdbool.h>
#define VK_NO_PROTOTYPES
#include <vulkan/vulkan.h>

#include "vulkan_emulation.h"

#define LOG(...) do { printf("VulkanEmulation: " __VA_ARGS__); printf("\n"); fflush(stdout); } while(0)

typedef struct {
    uint32_t api;
    // extensions reported by the driver
    bool extSync2, extMultiDraw, extDivisor, khrDivisor, extTimeline, extQueryReset, extRenderPass2;
    // features the driver really has
    bool sync2, multiDraw, divisor, drawParams, timeline, queryReset;
    VkPhysicalDeviceFeatures core;
} Caps;

static struct {
    bool sync2, multiDraw, divisor, multiDrawIndirect, fill, clamp;
} emu;

static PFN_vkGetInstanceProcAddr gipa;
static PFN_vkGetDeviceProcAddr gdpa;
static VkInstance instance;
static VkDevice device;

#define INST(name) PFN_##name name = (PFN_##name) gipa(instance, #name)
#define DEV(name) static PFN_##name r_##name
DEV(vkCmdPipelineBarrier); DEV(vkQueueSubmit); DEV(vkCmdSetEvent); DEV(vkCmdResetEvent);
DEV(vkCmdWaitEvents); DEV(vkCmdWriteTimestamp); DEV(vkCmdDraw); DEV(vkCmdDrawIndexed);
DEV(vkCmdDrawIndirect); DEV(vkCmdDrawIndexedIndirect); DEV(vkCreateGraphicsPipelines);

static bool enabled(void) {
    const char* value = getenv("COPPER_VK_EMULATION");
    return value != NULL && value[0] == '1';
}

// Lets a fully capable driver exercise the emulated paths when debugging
static bool forced(void) {
    const char* value = getenv("COPPER_VK_EMULATION_FORCE");
    return value != NULL && value[0] == '1';
}

static void* find_struct(const void* chain, VkStructureType type) {
    for(VkBaseOutStructure* s = (VkBaseOutStructure*) chain; s != NULL; s = s->pNext) {
        if(s->sType == type) return s;
    }
    return NULL;
}

/* ------------------------------ capability probe ------------------------------ */

static Caps probe(VkPhysicalDevice pd) {
    Caps c;
    memset(&c, 0, sizeof(c));
    INST(vkGetPhysicalDeviceProperties);
    INST(vkGetPhysicalDeviceFeatures);
    INST(vkGetPhysicalDeviceFeatures2);
    INST(vkEnumerateDeviceExtensionProperties);
    if(!vkGetPhysicalDeviceFeatures2) vkGetPhysicalDeviceFeatures2 =
            (PFN_vkGetPhysicalDeviceFeatures2) gipa(instance, "vkGetPhysicalDeviceFeatures2KHR");

    VkPhysicalDeviceProperties properties;
    vkGetPhysicalDeviceProperties(pd, &properties);
    c.api = properties.apiVersion;
    vkGetPhysicalDeviceFeatures(pd, &c.core);

    uint32_t count = 0;
    vkEnumerateDeviceExtensionProperties(pd, NULL, &count, NULL);
    VkExtensionProperties* list = calloc(count ? count : 1, sizeof(*list));
    if(list == NULL) return c;
    vkEnumerateDeviceExtensionProperties(pd, NULL, &count, list);
    for(uint32_t i = 0; i < count; i++) {
        const char* n = list[i].extensionName;
        if(!strcmp(n, "VK_KHR_synchronization2")) c.extSync2 = true;
        else if(!strcmp(n, "VK_EXT_multi_draw")) c.extMultiDraw = true;
        else if(!strcmp(n, "VK_EXT_vertex_attribute_divisor")) c.extDivisor = true;
        else if(!strcmp(n, "VK_KHR_vertex_attribute_divisor")) c.khrDivisor = true;
        else if(!strcmp(n, "VK_KHR_timeline_semaphore")) c.extTimeline = true;
        else if(!strcmp(n, "VK_EXT_host_query_reset")) c.extQueryReset = true;
        else if(!strcmp(n, "VK_KHR_create_renderpass2")) c.extRenderPass2 = true;
    }
    free(list);

    if(vkGetPhysicalDeviceFeatures2) {
        VkPhysicalDeviceSynchronization2Features sync2 = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SYNCHRONIZATION_2_FEATURES};
        VkPhysicalDeviceMultiDrawFeaturesEXT multi = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MULTI_DRAW_FEATURES_EXT, &sync2};
        VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT divisor = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_ATTRIBUTE_DIVISOR_FEATURES_EXT, &multi};
        VkPhysicalDeviceShaderDrawParametersFeatures params = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_DRAW_PARAMETERS_FEATURES, &divisor};
        VkPhysicalDeviceTimelineSemaphoreFeatures timeline = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_TIMELINE_SEMAPHORE_FEATURES, &params};
        VkPhysicalDeviceHostQueryResetFeatures reset = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_HOST_QUERY_RESET_FEATURES, &timeline};
        VkPhysicalDeviceFeatures2 features = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2, &reset};
        vkGetPhysicalDeviceFeatures2(pd, &features);
        c.sync2 = sync2.synchronization2;
        c.multiDraw = multi.multiDraw;
        c.divisor = divisor.vertexAttributeInstanceRateDivisor;
        c.drawParams = params.shaderDrawParameters;
        c.timeline = timeline.timelineSemaphore;
        c.queryReset = reset.hostQueryReset;
    }
    if(forced()) c.sync2 = c.multiDraw = c.extDivisor = false, c.core.multiDrawIndirect = c.core.fillModeNonSolid = VK_FALSE;
    return c;
}

/* ------------------------------ what the game is told ------------------------------ */

static void claim_features(VkPhysicalDeviceFeatures* f) {
    f->multiDrawIndirect = f->fillModeNonSolid = f->depthClamp = VK_TRUE;
}

static void spoof_properties(VkPhysicalDeviceProperties* p) {
    // The game refuses anything below 1.2, the missing core functions are routed to extensions
    if(p->apiVersion < VK_API_VERSION_1_2 && p->apiVersion >= VK_API_VERSION_1_1) p->apiVersion = VK_API_VERSION_1_2;
}

static VKAPI_ATTR void VKAPI_CALL w_vkGetPhysicalDeviceProperties(VkPhysicalDevice pd, VkPhysicalDeviceProperties* out) {
    INST(vkGetPhysicalDeviceProperties);
    vkGetPhysicalDeviceProperties(pd, out);
    spoof_properties(out);
}

static VKAPI_ATTR void VKAPI_CALL w_vkGetPhysicalDeviceProperties2(VkPhysicalDevice pd, VkPhysicalDeviceProperties2* out) {
    INST(vkGetPhysicalDeviceProperties2);
    if(!vkGetPhysicalDeviceProperties2) vkGetPhysicalDeviceProperties2 =
            (PFN_vkGetPhysicalDeviceProperties2) gipa(instance, "vkGetPhysicalDeviceProperties2KHR");
    vkGetPhysicalDeviceProperties2(pd, out);
    spoof_properties(&out->properties);
    Caps c = probe(pd);
    VkPhysicalDeviceMultiDrawPropertiesEXT* multi = find_struct(out->pNext, VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MULTI_DRAW_PROPERTIES_EXT);
    if(multi && !c.multiDraw) multi->maxMultiDrawCount = 1024;
    VkPhysicalDeviceVertexAttributeDivisorPropertiesEXT* divisor = find_struct(out->pNext, VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_ATTRIBUTE_DIVISOR_PROPERTIES_EXT);
    if(divisor && !c.extDivisor) divisor->maxVertexAttribDivisor = 1;
}

static VKAPI_ATTR void VKAPI_CALL w_vkGetPhysicalDeviceFeatures(VkPhysicalDevice pd, VkPhysicalDeviceFeatures* out) {
    INST(vkGetPhysicalDeviceFeatures);
    vkGetPhysicalDeviceFeatures(pd, out);
    claim_features(out);
}

static VKAPI_ATTR void VKAPI_CALL w_vkGetPhysicalDeviceFeatures2(VkPhysicalDevice pd, VkPhysicalDeviceFeatures2* out) {
    INST(vkGetPhysicalDeviceFeatures2);
    if(!vkGetPhysicalDeviceFeatures2) vkGetPhysicalDeviceFeatures2 =
            (PFN_vkGetPhysicalDeviceFeatures2) gipa(instance, "vkGetPhysicalDeviceFeatures2KHR");
    vkGetPhysicalDeviceFeatures2(pd, out);
    claim_features(&out->features);
    Caps c = probe(pd);
    for(VkBaseOutStructure* s = out->pNext; s != NULL; s = s->pNext) {
        switch((int) s->sType) {
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SYNCHRONIZATION_2_FEATURES:
                ((VkPhysicalDeviceSynchronization2Features*) s)->synchronization2 = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES:
                ((VkPhysicalDeviceVulkan13Features*) s)->synchronization2 = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MULTI_DRAW_FEATURES_EXT:
                ((VkPhysicalDeviceMultiDrawFeaturesEXT*) s)->multiDraw = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_ATTRIBUTE_DIVISOR_FEATURES_EXT:
                ((VkPhysicalDeviceVertexAttributeDivisorFeaturesEXT*) s)->vertexAttributeInstanceRateDivisor = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_DRAW_PARAMETERS_FEATURES:
                ((VkPhysicalDeviceShaderDrawParametersFeatures*) s)->shaderDrawParameters = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES:
                ((VkPhysicalDeviceVulkan11Features*) s)->shaderDrawParameters = VK_TRUE; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES: {
                // Only real support is reported, a 1.1 driver left this struct untouched
                VkPhysicalDeviceVulkan12Features* f = (VkPhysicalDeviceVulkan12Features*) s;
                if(c.api < VK_API_VERSION_1_2) {
                    f->timelineSemaphore = c.timeline;
                    f->hostQueryReset = c.queryReset;
                }
                break;
            }
            default: break;
        }
    }
}

static VKAPI_ATTR VkResult VKAPI_CALL w_vkEnumerateDeviceExtensionProperties(
        VkPhysicalDevice pd, const char* layer, uint32_t* count, VkExtensionProperties* out) {
    INST(vkEnumerateDeviceExtensionProperties);
    if(layer != NULL) return vkEnumerateDeviceExtensionProperties(pd, layer, count, out);
    uint32_t real = 0;
    VkResult result = vkEnumerateDeviceExtensionProperties(pd, NULL, &real, NULL);
    if(result != VK_SUCCESS) return result;
    VkExtensionProperties* all = calloc(real + 3, sizeof(*all));
    if(all == NULL) return VK_ERROR_OUT_OF_HOST_MEMORY;
    result = vkEnumerateDeviceExtensionProperties(pd, NULL, &real, all);
    Caps c = probe(pd);
    uint32_t total = real;
    const struct { bool present; const char* name; } extra[] = {
            {c.extSync2, "VK_KHR_synchronization2"},
            {c.extMultiDraw, "VK_EXT_multi_draw"},
            {c.extDivisor, "VK_EXT_vertex_attribute_divisor"},
    };
    for(int i = 0; i < 3; i++) {
        if(extra[i].present) continue;
        strcpy(all[total].extensionName, extra[i].name);
        all[total++].specVersion = 1;
    }
    if(out == NULL) {
        *count = total;
    } else {
        uint32_t copy = *count < total ? *count : total;
        memcpy(out, all, copy * sizeof(*all));
        *count = copy;
        if(copy < total) result = VK_INCOMPLETE;
    }
    free(all);
    return result;
}

/* ------------------------------ device creation ------------------------------ */

// The game owns the create info chain, every edit is recorded and undone afterwards
typedef struct { void* at; uint64_t old; size_t size; } Edit;
static Edit edits[64];
static int editCount;

static void edit(void* at, const void* value, size_t size) {
    if(editCount == 64) return;
    edits[editCount] = (Edit) {at, 0, size};
    memcpy(&edits[editCount++].old, at, size);
    memcpy(at, value, size);
}

static void revert(void) {
    while(editCount > 0) {
        editCount--;
        memcpy(edits[editCount].at, &edits[editCount].old, edits[editCount].size);
    }
}

static void disable(VkBool32* flag) {
    VkBool32 off = VK_FALSE;
    if(*flag) edit(flag, &off, sizeof(off));
}

static void adjust_core(VkPhysicalDeviceFeatures* f, const Caps* c) {
    if(!c->core.multiDrawIndirect) f->multiDrawIndirect = VK_FALSE;
    if(!c->core.fillModeNonSolid) f->fillModeNonSolid = VK_FALSE;
    if(!c->core.depthClamp) f->depthClamp = VK_FALSE;
}

static VKAPI_ATTR VkResult VKAPI_CALL w_vkCreateDevice(
        VkPhysicalDevice pd, const VkDeviceCreateInfo* info, const VkAllocationCallbacks* alloc, VkDevice* out) {
    INST(vkCreateDevice);
    Caps c = probe(pd);
    // The feature alone is not enough, the extension name must exist for the driver to accept it
    emu.sync2 = !(c.sync2 && c.extSync2);
    emu.multiDraw = !(c.multiDraw && c.extMultiDraw);
    emu.divisor = !(c.divisor && (c.extDivisor || c.khrDivisor));
    emu.multiDrawIndirect = !c.core.multiDrawIndirect;
    emu.fill = !c.core.fillModeNonSolid;
    emu.clamp = !c.core.depthClamp;
    bool old = c.api < VK_API_VERSION_1_2;

    const char** extensions = calloc(info->enabledExtensionCount + 3, sizeof(char*));
    if(extensions == NULL) return VK_ERROR_OUT_OF_HOST_MEMORY;
    uint32_t extensionCount = 0;
    bool hasTimeline = false, hasReset = false, hasPass2 = false;
    for(uint32_t i = 0; i < info->enabledExtensionCount; i++) {
        const char* n = info->ppEnabledExtensionNames[i];
        if(emu.sync2 && !strcmp(n, "VK_KHR_synchronization2")) continue;
        if(emu.multiDraw && !strcmp(n, "VK_EXT_multi_draw")) continue;
        if(!strcmp(n, "VK_EXT_vertex_attribute_divisor")) {
            if(emu.divisor) continue;
            // Some drivers only ship the promoted KHR version, its structures are compatible
            if(!c.extDivisor) n = "VK_KHR_vertex_attribute_divisor";
        }
        hasTimeline |= !strcmp(n, "VK_KHR_timeline_semaphore");
        hasReset |= !strcmp(n, "VK_EXT_host_query_reset");
        hasPass2 |= !strcmp(n, "VK_KHR_create_renderpass2");
        extensions[extensionCount++] = n;
    }
    if(old && c.extTimeline && !hasTimeline) extensions[extensionCount++] = "VK_KHR_timeline_semaphore";
    if(old && c.extQueryReset && !hasReset) extensions[extensionCount++] = "VK_EXT_host_query_reset";
    if(old && c.extRenderPass2 && !hasPass2) extensions[extensionCount++] = "VK_KHR_create_renderpass2";

    VkPhysicalDeviceTimelineSemaphoreFeatures timeline = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_TIMELINE_SEMAPHORE_FEATURES};
    VkPhysicalDeviceHostQueryResetFeatures reset = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_HOST_QUERY_RESET_FEATURES};
    VkPhysicalDeviceShaderDrawParametersFeatures params = {VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_DRAW_PARAMETERS_FEATURES};

    VkDeviceCreateInfo copy = *info;
    copy.enabledExtensionCount = extensionCount;
    copy.ppEnabledExtensionNames = extensions;

    VkBaseOutStructure** link = (VkBaseOutStructure**) &copy.pNext;
    bool add12 = false, add11 = false;
    while(*link != NULL) {
        VkBaseOutStructure* s = *link;
        bool drop = false;
        switch((int) s->sType) {
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SYNCHRONIZATION_2_FEATURES: drop = emu.sync2; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_MULTI_DRAW_FEATURES_EXT: drop = emu.multiDraw; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VERTEX_ATTRIBUTE_DIVISOR_FEATURES_EXT: drop = emu.divisor; break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_3_FEATURES:
                drop = c.api < VK_API_VERSION_1_3;
                if(!drop && emu.sync2) disable(&((VkPhysicalDeviceVulkan13Features*) s)->synchronization2);
                break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_2_FEATURES: {
                VkPhysicalDeviceVulkan12Features* f = (VkPhysicalDeviceVulkan12Features*) s;
                if((drop = old)) {
                    add12 = true;
                    timeline.timelineSemaphore = f->timelineSemaphore && c.timeline;
                    reset.hostQueryReset = f->hostQueryReset && c.queryReset;
                }
                break;
            }
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_VULKAN_1_1_FEATURES: {
                VkPhysicalDeviceVulkan11Features* f = (VkPhysicalDeviceVulkan11Features*) s;
                if((drop = old)) {
                    add11 = true;
                    params.shaderDrawParameters = f->shaderDrawParameters && c.drawParams;
                } else if(!c.drawParams) disable(&f->shaderDrawParameters);
                break;
            }
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_SHADER_DRAW_PARAMETERS_FEATURES:
                if(!c.drawParams) disable(&((VkPhysicalDeviceShaderDrawParametersFeatures*) s)->shaderDrawParameters);
                break;
            case VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_FEATURES_2: {
                VkPhysicalDeviceFeatures* f = &((VkPhysicalDeviceFeatures2*) s)->features;
                if(!c.core.multiDrawIndirect) disable(&f->multiDrawIndirect);
                if(!c.core.fillModeNonSolid) disable(&f->fillModeNonSolid);
                if(!c.core.depthClamp) disable(&f->depthClamp);
                break;
            }
            default: break;
        }
        if(drop) {
            if((void*) link == (void*) &copy.pNext) *link = s->pNext;
            else edit(link, &s->pNext, sizeof(s->pNext));
        } else link = &s->pNext;
    }
    // Replacements go in front of the chain, so nothing of the game is touched
    if(add12 && c.extTimeline) timeline.pNext = (void*) copy.pNext, copy.pNext = &timeline;
    if(add12 && c.extQueryReset) reset.pNext = (void*) copy.pNext, copy.pNext = &reset;
    if(add11 && params.shaderDrawParameters) params.pNext = (void*) copy.pNext, copy.pNext = &params;

    VkPhysicalDeviceFeatures core;
    if(info->pEnabledFeatures) {
        core = *info->pEnabledFeatures;
        adjust_core(&core, &c);
        copy.pEnabledFeatures = &core;
    }

    for(uint32_t i = 0; i < extensionCount; i++) LOG("enabling %s", extensions[i]);
    VkResult result = vkCreateDevice(pd, &copy, alloc, out);
    revert();
    free(extensions);
    LOG("vkCreateDevice=%d api=%u.%u emulating sync2=%d multiDraw=%d divisor=%d indirect=%d fill=%d clamp=%d",
        result, VK_VERSION_MAJOR(c.api), VK_VERSION_MINOR(c.api), emu.sync2, emu.multiDraw,
        emu.divisor, emu.multiDrawIndirect, emu.fill, emu.clamp);
    if(result != VK_SUCCESS) return result;

    device = *out;
    gdpa = (PFN_vkGetDeviceProcAddr) gipa(instance, "vkGetDeviceProcAddr");
#define LOAD(name) r_##name = (PFN_##name) gdpa(device, #name)
    LOAD(vkCmdPipelineBarrier); LOAD(vkQueueSubmit); LOAD(vkCmdSetEvent); LOAD(vkCmdResetEvent);
    LOAD(vkCmdWaitEvents); LOAD(vkCmdWriteTimestamp); LOAD(vkCmdDraw); LOAD(vkCmdDrawIndexed);
    LOAD(vkCmdDrawIndirect); LOAD(vkCmdDrawIndexedIndirect); LOAD(vkCreateGraphicsPipelines);
#undef LOAD
    return result;
}

/* ------------------------------ synchronization2 ------------------------------ */

static VkPipelineStageFlags stages(VkPipelineStageFlags2 in, VkPipelineStageFlags none) {
    VkPipelineStageFlags out = (VkPipelineStageFlags) in;
    if(in & (VK_PIPELINE_STAGE_2_COPY_BIT | VK_PIPELINE_STAGE_2_RESOLVE_BIT |
             VK_PIPELINE_STAGE_2_BLIT_BIT | VK_PIPELINE_STAGE_2_CLEAR_BIT)) out |= VK_PIPELINE_STAGE_TRANSFER_BIT;
    if(in & (VK_PIPELINE_STAGE_2_INDEX_INPUT_BIT | VK_PIPELINE_STAGE_2_VERTEX_ATTRIBUTE_INPUT_BIT))
        out |= VK_PIPELINE_STAGE_VERTEX_INPUT_BIT;
    if(in & VK_PIPELINE_STAGE_2_PRE_RASTERIZATION_SHADERS_BIT) out |= VK_PIPELINE_STAGE_VERTEX_SHADER_BIT;
    return out ? out : none;
}

static VkAccessFlags access_mask(VkAccessFlags2 in) {
    VkAccessFlags out = (VkAccessFlags) in;
    if(in & (VK_ACCESS_2_SHADER_SAMPLED_READ_BIT | VK_ACCESS_2_SHADER_STORAGE_READ_BIT)) out |= VK_ACCESS_SHADER_READ_BIT;
    if(in & VK_ACCESS_2_SHADER_STORAGE_WRITE_BIT) out |= VK_ACCESS_SHADER_WRITE_BIT;
    return out;
}

static VkImageLayout layout(VkImageLayout in, VkImageAspectFlags aspect) {
    bool color = aspect & VK_IMAGE_ASPECT_COLOR_BIT;
    if(in == VK_IMAGE_LAYOUT_READ_ONLY_OPTIMAL)
        return color ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : VK_IMAGE_LAYOUT_DEPTH_STENCIL_READ_ONLY_OPTIMAL;
    if(in == VK_IMAGE_LAYOUT_ATTACHMENT_OPTIMAL)
        return color ? VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL : VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;
    return in;
}

typedef struct {
    VkPipelineStageFlags src, dst;
    VkMemoryBarrier* memory;
    VkBufferMemoryBarrier* buffers;
    VkImageMemoryBarrier* images;
    uint32_t memoryCount, bufferCount, imageCount;
} Barriers;

// Appends the barriers of one dependency info to the Vulkan 1.0 lists
static void translate(const VkDependencyInfo* d, Barriers* b) {
    for(uint32_t i = 0; i < d->memoryBarrierCount; i++) {
        const VkMemoryBarrier2* in = &d->pMemoryBarriers[i];
        b->src |= stages(in->srcStageMask, 0);
        b->dst |= stages(in->dstStageMask, 0);
        b->memory[b->memoryCount++] = (VkMemoryBarrier) {VK_STRUCTURE_TYPE_MEMORY_BARRIER, NULL,
                access_mask(in->srcAccessMask), access_mask(in->dstAccessMask)};
    }
    for(uint32_t i = 0; i < d->bufferMemoryBarrierCount; i++) {
        const VkBufferMemoryBarrier2* in = &d->pBufferMemoryBarriers[i];
        b->src |= stages(in->srcStageMask, 0);
        b->dst |= stages(in->dstStageMask, 0);
        b->buffers[b->bufferCount++] = (VkBufferMemoryBarrier) {VK_STRUCTURE_TYPE_BUFFER_MEMORY_BARRIER, NULL,
                access_mask(in->srcAccessMask), access_mask(in->dstAccessMask),
                in->srcQueueFamilyIndex, in->dstQueueFamilyIndex, in->buffer, in->offset, in->size};
    }
    for(uint32_t i = 0; i < d->imageMemoryBarrierCount; i++) {
        const VkImageMemoryBarrier2* in = &d->pImageMemoryBarriers[i];
        VkImageAspectFlags aspect = in->subresourceRange.aspectMask;
        b->src |= stages(in->srcStageMask, 0);
        b->dst |= stages(in->dstStageMask, 0);
        b->images[b->imageCount++] = (VkImageMemoryBarrier) {VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER, NULL,
                access_mask(in->srcAccessMask), access_mask(in->dstAccessMask),
                layout(in->oldLayout, aspect), layout(in->newLayout, aspect),
                in->srcQueueFamilyIndex, in->dstQueueFamilyIndex, in->image, in->subresourceRange};
    }
}

static bool collect(uint32_t count, const VkDependencyInfo* infos, Barriers* b) {
    uint32_t m = 0, buf = 0, img = 0;
    for(uint32_t i = 0; i < count; i++) {
        m += infos[i].memoryBarrierCount;
        buf += infos[i].bufferMemoryBarrierCount;
        img += infos[i].imageMemoryBarrierCount;
    }
    memset(b, 0, sizeof(*b));
    b->memory = malloc((m + 1) * sizeof(*b->memory));
    b->buffers = malloc((buf + 1) * sizeof(*b->buffers));
    b->images = malloc((img + 1) * sizeof(*b->images));
    if(!b->memory || !b->buffers || !b->images) return false;
    for(uint32_t i = 0; i < count; i++) translate(&infos[i], b);
    if(!b->src) b->src = VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
    if(!b->dst) b->dst = VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT;
    return true;
}

static void release(Barriers* b) {
    free(b->memory);
    free(b->buffers);
    free(b->images);
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdPipelineBarrier2(VkCommandBuffer cmd, const VkDependencyInfo* info) {
    Barriers b;
    if(collect(1, info, &b)) r_vkCmdPipelineBarrier(cmd, b.src, b.dst, info->dependencyFlags,
            b.memoryCount, b.memory, b.bufferCount, b.buffers, b.imageCount, b.images);
    release(&b);
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdSetEvent2(VkCommandBuffer cmd, VkEvent event, const VkDependencyInfo* info) {
    Barriers b;
    if(collect(1, info, &b)) r_vkCmdSetEvent(cmd, event, b.src);
    release(&b);
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdResetEvent2(VkCommandBuffer cmd, VkEvent event, VkPipelineStageFlags2 mask) {
    r_vkCmdResetEvent(cmd, event, stages(mask, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT));
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdWaitEvents2(VkCommandBuffer cmd, uint32_t count,
        const VkEvent* events, const VkDependencyInfo* infos) {
    Barriers b;
    if(collect(count, infos, &b)) r_vkCmdWaitEvents(cmd, count, events, b.src, b.dst,
            b.memoryCount, b.memory, b.bufferCount, b.buffers, b.imageCount, b.images);
    release(&b);
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdWriteTimestamp2(VkCommandBuffer cmd, VkPipelineStageFlags2 mask,
        VkQueryPool pool, uint32_t query) {
    VkPipelineStageFlags stage = stages(mask, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT);
    // Only a single bit is allowed here, keep the latest one
    while(stage & (stage - 1)) stage &= stage - 1;
    r_vkCmdWriteTimestamp(cmd, (VkPipelineStageFlagBits) stage, pool, query);
}

static VKAPI_ATTR VkResult VKAPI_CALL w_vkQueueSubmit2(VkQueue queue, uint32_t count,
        const VkSubmitInfo2* submits, VkFence fence) {
    if(count == 0) return r_vkQueueSubmit(queue, 0, NULL, fence);
    // One vkQueueSubmit for all batches, the fence must only signal once everything is done
    size_t waits = 0, commands = 0, signals = 0;
    for(uint32_t i = 0; i < count; i++) {
        waits += submits[i].waitSemaphoreInfoCount;
        commands += submits[i].commandBufferInfoCount;
        signals += submits[i].signalSemaphoreInfoCount;
    }
    VkSubmitInfo* out = calloc(count, sizeof(*out));
    VkTimelineSemaphoreSubmitInfo* timelines = calloc(count, sizeof(*timelines));
    VkSemaphore* semaphores = calloc(waits + signals + 1, sizeof(*semaphores));
    uint64_t* values = calloc(waits + signals + 1, sizeof(*values));
    VkPipelineStageFlags* masks = calloc(waits + 1, sizeof(*masks));
    VkCommandBuffer* buffers = calloc(commands + 1, sizeof(*buffers));
    VkResult result = VK_ERROR_OUT_OF_HOST_MEMORY;
    if(out && timelines && semaphores && values && masks && buffers) {
        size_t s = 0, m = 0, c = 0;
        for(uint32_t i = 0; i < count; i++) {
            const VkSubmitInfo2* in = &submits[i];
            out[i] = (VkSubmitInfo) {VK_STRUCTURE_TYPE_SUBMIT_INFO, &timelines[i]};
            timelines[i].sType = VK_STRUCTURE_TYPE_TIMELINE_SEMAPHORE_SUBMIT_INFO;

            out[i].waitSemaphoreCount = timelines[i].waitSemaphoreValueCount = in->waitSemaphoreInfoCount;
            out[i].pWaitSemaphores = &semaphores[s];
            timelines[i].pWaitSemaphoreValues = &values[s];
            out[i].pWaitDstStageMask = &masks[m];
            for(uint32_t j = 0; j < in->waitSemaphoreInfoCount; j++, s++, m++) {
                semaphores[s] = in->pWaitSemaphoreInfos[j].semaphore;
                values[s] = in->pWaitSemaphoreInfos[j].value;
                masks[m] = stages(in->pWaitSemaphoreInfos[j].stageMask, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT);
            }

            out[i].commandBufferCount = in->commandBufferInfoCount;
            out[i].pCommandBuffers = &buffers[c];
            for(uint32_t j = 0; j < in->commandBufferInfoCount; j++) buffers[c++] = in->pCommandBufferInfos[j].commandBuffer;

            out[i].signalSemaphoreCount = timelines[i].signalSemaphoreValueCount = in->signalSemaphoreInfoCount;
            out[i].pSignalSemaphores = &semaphores[s];
            timelines[i].pSignalSemaphoreValues = &values[s];
            for(uint32_t j = 0; j < in->signalSemaphoreInfoCount; j++, s++) {
                semaphores[s] = in->pSignalSemaphoreInfos[j].semaphore;
                values[s] = in->pSignalSemaphoreInfos[j].value;
            }
        }
        result = r_vkQueueSubmit(queue, count, out, fence);
    }
    free(out); free(timelines); free(semaphores); free(values); free(masks); free(buffers);
    return result;
}

/* ------------------------------ draws and pipelines ------------------------------ */

static VKAPI_ATTR void VKAPI_CALL w_vkCmdDrawMultiEXT(VkCommandBuffer cmd, uint32_t count,
        const VkMultiDrawInfoEXT* draws, uint32_t instances, uint32_t firstInstance, uint32_t stride) {
    const uint8_t* at = (const uint8_t*) draws;
    for(uint32_t i = 0; i < count; i++, at += stride) {
        const VkMultiDrawInfoEXT* d = (const VkMultiDrawInfoEXT*) at;
        r_vkCmdDraw(cmd, d->vertexCount, instances, d->firstVertex, firstInstance);
    }
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdDrawMultiIndexedEXT(VkCommandBuffer cmd, uint32_t count,
        const VkMultiDrawIndexedInfoEXT* draws, uint32_t instances, uint32_t firstInstance,
        uint32_t stride, const int32_t* vertexOffset) {
    const uint8_t* at = (const uint8_t*) draws;
    for(uint32_t i = 0; i < count; i++, at += stride) {
        const VkMultiDrawIndexedInfoEXT* d = (const VkMultiDrawIndexedInfoEXT*) at;
        r_vkCmdDrawIndexed(cmd, d->indexCount, instances, d->firstIndex,
                vertexOffset ? *vertexOffset : d->vertexOffset, firstInstance);
    }
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdDrawIndirect(VkCommandBuffer cmd, VkBuffer buffer,
        VkDeviceSize offset, uint32_t count, uint32_t stride) {
    for(uint32_t i = 0; i < count; i++) r_vkCmdDrawIndirect(cmd, buffer, offset + (VkDeviceSize) i * stride, 1, stride);
}

static VKAPI_ATTR void VKAPI_CALL w_vkCmdDrawIndexedIndirect(VkCommandBuffer cmd, VkBuffer buffer,
        VkDeviceSize offset, uint32_t count, uint32_t stride) {
    for(uint32_t i = 0; i < count; i++) r_vkCmdDrawIndexedIndirect(cmd, buffer, offset + (VkDeviceSize) i * stride, 1, stride);
}

static VKAPI_ATTR VkResult VKAPI_CALL w_vkCreateGraphicsPipelines(VkDevice dev, VkPipelineCache cache,
        uint32_t count, const VkGraphicsPipelineCreateInfo* infos,
        const VkAllocationCallbacks* alloc, VkPipeline* out) {
    VkGraphicsPipelineCreateInfo* copy = malloc(count * sizeof(*copy));
    VkPipelineRasterizationStateCreateInfo* raster = malloc(count * sizeof(*raster));
    VkPipelineVertexInputStateCreateInfo* input = malloc(count * sizeof(*input));
    VkResult result = VK_ERROR_OUT_OF_HOST_MEMORY;
    if(copy && raster && input) {
        for(uint32_t i = 0; i < count; i++) {
            copy[i] = infos[i];
            if(infos[i].pRasterizationState) {
                raster[i] = *infos[i].pRasterizationState;
                if(emu.fill) raster[i].polygonMode = VK_POLYGON_MODE_FILL;
                if(emu.clamp) raster[i].depthClampEnable = VK_FALSE;
                copy[i].pRasterizationState = &raster[i];
            }
            if(emu.divisor && infos[i].pVertexInputState) {
                input[i] = *infos[i].pVertexInputState;
                const VkBaseInStructure* next = input[i].pNext;
                // Divisors of 1 are plain instancing, anything else cannot be reproduced
                if(next && next->sType == VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_DIVISOR_STATE_CREATE_INFO_EXT) {
                    const VkPipelineVertexInputDivisorStateCreateInfoEXT* d = (const void*) next;
                    for(uint32_t j = 0; j < d->vertexBindingDivisorCount; j++) {
                        if(d->pVertexBindingDivisors[j].divisor != 1) LOG("divisor %u is not supported, using 1",
                                                                          d->pVertexBindingDivisors[j].divisor);
                    }
                    input[i].pNext = next->pNext;
                }
                copy[i].pVertexInputState = &input[i];
            }
        }
        result = r_vkCreateGraphicsPipelines(dev, cache, count, copy, alloc, out);
    }
    free(copy); free(raster); free(input);
    return result;
}

/* ------------------------------ dispatch ------------------------------ */

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL w_vkGetDeviceProcAddr(VkDevice dev, const char* name) {
    void* real = (void*) gdpa(dev, name);
    return (PFN_vkVoidFunction) vulkan_emulation_wrap(name, real);
}

static VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL w_vkGetInstanceProcAddr(VkInstance in, const char* name) {
    void* real = (void*) gipa(in, name);
    return (PFN_vkVoidFunction) vulkan_emulation_wrap(name, real);
}

static VKAPI_ATTR VkResult VKAPI_CALL w_vkCreateInstance(const VkInstanceCreateInfo* info,
        const VkAllocationCallbacks* alloc, VkInstance* out) {
    PFN_vkCreateInstance create = (PFN_vkCreateInstance) gipa(NULL, "vkCreateInstance");
    VkResult result = create(info, alloc, out);
    if(result == VK_SUCCESS) instance = *out;
    return result;
}

// Minecraft refuses Vulkan if SDL and LWJGL disagree on vkGetInstanceProcAddr, so the pointer
// SDL hands to Java has to be replaced by the same wrapper
static void* (*sdlGetInstanceProcAddr)(void);

static void* w_SDL_Vulkan_GetVkGetInstanceProcAddr(void) {
    return vulkan_emulation_wrap("vkGetInstanceProcAddr", sdlGetInstanceProcAddr());
}

static bool is(const char* name, const char* base, const char* suffix) {
    size_t length = strlen(base);
    return !strncmp(name, base, length) && (!name[length] || !strcmp(name + length, suffix));
}

void* vulkan_emulation_wrap(const char* name, void* real) {
    if(name == NULL || !enabled()) return real;

    if(!strcmp(name, "SDL_Vulkan_GetVkGetInstanceProcAddr")) {
        if(!real) return real;
        sdlGetInstanceProcAddr = (void* (*)(void)) real;
        return (void*) w_SDL_Vulkan_GetVkGetInstanceProcAddr;
    }

    if(!strcmp(name, "vkGetInstanceProcAddr")) {
        if(!real) return real;
        if(real != (void*) w_vkGetInstanceProcAddr) gipa = (PFN_vkGetInstanceProcAddr) real;
        return (void*) w_vkGetInstanceProcAddr;
    }
    if(!gipa) return real;
    if(!strcmp(name, "vkGetDeviceProcAddr")) {
        if(!real) return real;
        if(real != (void*) w_vkGetDeviceProcAddr) gdpa = (PFN_vkGetDeviceProcAddr) real;
        return (void*) w_vkGetDeviceProcAddr;
    }

#define ALWAYS(base) if(is(name, #base, "KHR")) return real ? (void*) w_##base : NULL
    ALWAYS(vkGetPhysicalDeviceProperties);
    ALWAYS(vkGetPhysicalDeviceProperties2);
    ALWAYS(vkGetPhysicalDeviceFeatures);
    ALWAYS(vkGetPhysicalDeviceFeatures2);
#undef ALWAYS
    if(!strcmp(name, "vkCreateInstance")) return real ? (void*) w_vkCreateInstance : NULL;
    if(!strcmp(name, "vkCreateDevice")) return real ? (void*) w_vkCreateDevice : NULL;
    if(!strcmp(name, "vkEnumerateDeviceExtensionProperties"))
        return real ? (void*) w_vkEnumerateDeviceExtensionProperties : NULL;

    // Everything below depends on what the created device is missing
    if(!device) return real;
#define EMULATE(flag, base, suffix) if(emu.flag && is(name, #base, suffix)) return (void*) w_##base
    EMULATE(sync2, vkCmdPipelineBarrier2, "KHR");
    EMULATE(sync2, vkCmdSetEvent2, "KHR");
    EMULATE(sync2, vkCmdResetEvent2, "KHR");
    EMULATE(sync2, vkCmdWaitEvents2, "KHR");
    EMULATE(sync2, vkCmdWriteTimestamp2, "KHR");
    EMULATE(sync2, vkQueueSubmit2, "KHR");
    EMULATE(multiDraw, vkCmdDrawMultiEXT, "");
    EMULATE(multiDraw, vkCmdDrawMultiIndexedEXT, "");
    EMULATE(multiDrawIndirect, vkCmdDrawIndirect, "");
    EMULATE(multiDrawIndirect, vkCmdDrawIndexedIndirect, "");
#undef EMULATE
    if((emu.fill || emu.clamp || emu.divisor) && !strcmp(name, "vkCreateGraphicsPipelines"))
        return (void*) w_vkCreateGraphicsPipelines;

    // Core 1.2 names on a 1.1 driver
    if(!real && gdpa) {
        char alias[128];
        snprintf(alias, sizeof(alias), "%sKHR", name);
        real = (void*) gdpa(device, alias);
        if(!real) {
            snprintf(alias, sizeof(alias), "%sEXT", name);
            real = (void*) gdpa(device, alias);
        }
    }
    return real;
}
