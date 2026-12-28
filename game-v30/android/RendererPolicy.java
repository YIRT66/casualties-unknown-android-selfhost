package com.casualtiesport.selfhost;

/** 与游戏原有的自动、OpenGL ES、Vulkan 三个选项对应。 */
final class RendererPolicy {
    static final int AUTO = 0, GLES = 1, VULKAN = 2;
    static final String SAFE_ARGS = "-force-gles -force-gfx-direct";
    static final String VULKAN_ARGS = "-force-vulkan -force-gfx-direct";

    final boolean vulkan;
    final boolean fellBack;

    RendererPolicy(int choice, boolean supported, boolean pending) {
        vulkan = choice == VULKAN && supported && !pending;
        fellBack = choice == VULKAN && !vulkan;
    }

    String arguments(String original) {
        // 启动器若沿用上次的图形参数，不能让它覆盖本次设置或重新启用 Graphics Jobs。
        String args = original == null ? "" : original.replaceAll(
                "(?i)(?<!\\S)-force-(?:gles\\S*|vulkan\\S*|gfx-\\S*)(?=\\s|$)", "").trim();
        return (args.isEmpty() ? "" : args + " ") + (vulkan ? VULKAN_ARGS : SAFE_ARGS);
    }
}
