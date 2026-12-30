#ifndef COPPER_VULKAN_EMULATION_H
#define COPPER_VULKAN_EMULATION_H

// Returns the function the game should use in place of the driver one (or real itself)
void* vulkan_emulation_wrap(const char* name, void* real);

#endif
