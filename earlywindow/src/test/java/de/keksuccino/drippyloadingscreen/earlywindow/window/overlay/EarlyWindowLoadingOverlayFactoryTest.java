package de.keksuccino.drippyloadingscreen.earlywindow.window.overlay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Runs the factory against small stand-ins of the game classes, compiled into their own class loader, which plays the game layer.
 */
class EarlyWindowLoadingOverlayFactoryTest {

    private static final String MINECRAFT = "net.minecraft.client.Minecraft";
    private static final String RELOAD_INSTANCE = "net.minecraft.server.packs.resources.ReloadInstance";
    private static final String VANILLA_OVERLAY = "net.minecraft.client.gui.screens.LoadingOverlay";
    private static final String DRIPPY_OVERLAY = "de.keksuccino.drippyloadingscreen.neoforge.CustomLoadingOverlay";

    private static final Map<String, String> MINECRAFT_SOURCES = Map.of(
            MINECRAFT, """
                    package net.minecraft.client;
                    public class Minecraft {}
                    """,
            RELOAD_INSTANCE, """
                    package net.minecraft.server.packs.resources;
                    public interface ReloadInstance {}
                    """,
            VANILLA_OVERLAY, """
                    package net.minecraft.client.gui.screens;
                    import java.util.Optional;
                    import java.util.function.Consumer;
                    import net.minecraft.client.Minecraft;
                    import net.minecraft.server.packs.resources.ReloadInstance;
                    public class LoadingOverlay {
                        public final Minecraft minecraft;
                        public final ReloadInstance reload;
                        public final Consumer<Optional<Throwable>> onFinish;
                        public final boolean fadeIn;
                        public LoadingOverlay(Minecraft minecraft, ReloadInstance reload, Consumer<Optional<Throwable>> onFinish, boolean fadeIn) {
                            this.minecraft = minecraft;
                            this.reload = reload;
                            this.onFinish = onFinish;
                            this.fadeIn = fadeIn;
                        }
                    }
                    """);

    private static final String DRIPPY_OVERLAY_SOURCE = """
            package de.keksuccino.drippyloadingscreen.neoforge;
            import java.util.Optional;
            import java.util.function.Consumer;
            import net.minecraft.client.Minecraft;
            import net.minecraft.client.gui.screens.LoadingOverlay;
            import net.minecraft.server.packs.resources.ReloadInstance;
            public class CustomLoadingOverlay extends LoadingOverlay {
                public CustomLoadingOverlay(Minecraft minecraft, ReloadInstance reload, Consumer<Optional<Throwable>> onFinish, boolean fadeIn) {
                    super(minecraft, reload, onFinish, fadeIn);
                }
            }
            """;

    @TempDir
    Path tempDir;

    @Test
    void createsDrippyOverlayWhenDrippyIsLoaded() throws Exception {
        try (URLClassLoader gameLayer = compileGameLayer(Map.of(DRIPPY_OVERLAY, DRIPPY_OVERLAY_SOURCE))) {
            assertOverlayCreated(gameLayer, DRIPPY_OVERLAY);
        }
    }

    @Test
    void fallsBackToVanillaOverlayWhenDrippyIsNotLoaded() throws Exception {
        // NeoForge only loads Minecraft and itself when a dependency is missing, so Drippy's overlay class is not in the game layer
        try (URLClassLoader gameLayer = compileGameLayer(Map.of())) {
            assertOverlayCreated(gameLayer, VANILLA_OVERLAY);
        }
    }

    @Test
    void fallsBackToVanillaOverlayWhenDrippyOverlayHasNoMatchingConstructor() throws Exception {
        String incompatibleOverlay = """
                package de.keksuccino.drippyloadingscreen.neoforge;
                import net.minecraft.client.gui.screens.LoadingOverlay;
                public class CustomLoadingOverlay extends LoadingOverlay {
                    public CustomLoadingOverlay() {
                        super(null, null, null, false);
                    }
                }
                """;
        try (URLClassLoader gameLayer = compileGameLayer(Map.of(DRIPPY_OVERLAY, incompatibleOverlay))) {
            assertOverlayCreated(gameLayer, VANILLA_OVERLAY);
        }
    }

    @Test
    void failsWhenMinecraftIsMissing() throws Exception {
        try (URLClassLoader emptyGameLayer = new URLClassLoader(new URL[0], ClassLoader.getPlatformClassLoader())) {
            assertThrows(IllegalStateException.class, () -> EarlyWindowLoadingOverlayFactory.resolve(emptyGameLayer));
        }
    }

    @Test
    void reportsExceptionsOfTheOverlayConstructor() throws Exception {
        String brokenOverlay = """
                package de.keksuccino.drippyloadingscreen.neoforge;
                import java.util.Optional;
                import java.util.function.Consumer;
                import net.minecraft.client.Minecraft;
                import net.minecraft.client.gui.screens.LoadingOverlay;
                import net.minecraft.server.packs.resources.ReloadInstance;
                public class CustomLoadingOverlay extends LoadingOverlay {
                    public CustomLoadingOverlay(Minecraft minecraft, ReloadInstance reload, Consumer<Optional<Throwable>> onFinish, boolean fadeIn) {
                        super(minecraft, reload, onFinish, fadeIn);
                        throw new UnsupportedOperationException("broken overlay");
                    }
                }
                """;
        try (URLClassLoader gameLayer = compileGameLayer(Map.of(DRIPPY_OVERLAY, brokenOverlay))) {
            EarlyWindowLoadingOverlayFactory factory = EarlyWindowLoadingOverlayFactory.resolve(gameLayer);
            Object minecraft = gameLayer.loadClass(MINECRAFT).getConstructor().newInstance();
            IllegalStateException exception = assertThrows(IllegalStateException.class, () -> factory.create(minecraft, newReloadInstance(gameLayer), result -> {}, false));
            assertInstanceOf(UnsupportedOperationException.class, exception.getCause());
        }
    }

    private static void assertOverlayCreated(URLClassLoader gameLayer, String expectedOverlayClass) throws Exception {
        EarlyWindowLoadingOverlayFactory factory = EarlyWindowLoadingOverlayFactory.resolve(gameLayer);
        Object minecraft = gameLayer.loadClass(MINECRAFT).getConstructor().newInstance();
        Object reloadInstance = newReloadInstance(gameLayer);
        Consumer<Optional<Throwable>> onFinish = result -> {};

        Object overlay = factory.create(minecraft, reloadInstance, onFinish, true);

        assertNotNull(overlay);
        assertEquals(expectedOverlayClass, overlay.getClass().getName());
        assertSame(gameLayer, overlay.getClass().getClassLoader(), "overlay has to come from the game layer");
        Class<?> vanillaOverlay = gameLayer.loadClass(VANILLA_OVERLAY);
        assertSame(minecraft, vanillaOverlay.getField("minecraft").get(overlay));
        assertSame(reloadInstance, vanillaOverlay.getField("reload").get(overlay));
        assertSame(onFinish, vanillaOverlay.getField("onFinish").get(overlay));
        assertTrue((boolean) vanillaOverlay.getField("fadeIn").get(overlay));
    }

    private static Object newReloadInstance(ClassLoader gameLayer) throws ClassNotFoundException {
        Class<?> reloadInstanceClass = gameLayer.loadClass(RELOAD_INSTANCE);
        return Proxy.newProxyInstance(gameLayer, new Class<?>[] {reloadInstanceClass}, (proxy, method, args) -> null);
    }

    /**
     * Compiles the Minecraft stand-ins plus the given extra classes into a class loader that only sees them and the JDK.
     */
    private URLClassLoader compileGameLayer(Map<String, String> extraSources) throws IOException {
        Path root = Files.createTempDirectory(this.tempDir, "game-layer");
        Path sourceDir = root.resolve("src");
        Path classDir = Files.createDirectories(root.resolve("classes"));
        List<String> arguments = new ArrayList<>(List.of("-d", classDir.toString()));
        for (Map<String, String> sources : List.of(MINECRAFT_SOURCES, extraSources)) {
            for (Map.Entry<String, String> source : sources.entrySet()) {
                Path sourceFile = sourceDir.resolve(source.getKey().replace('.', '/') + ".java");
                Files.createDirectories(sourceFile.getParent());
                Files.writeString(sourceFile, source.getValue(), StandardCharsets.UTF_8);
                arguments.add(sourceFile.toString());
            }
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "tests need to run on a JDK");
        ByteArrayOutputStream compilerOutput = new ByteArrayOutputStream();
        int result = compiler.run(null, compilerOutput, compilerOutput, arguments.toArray(String[]::new));
        assertEquals(0, result, () -> "Failed to compile game layer stand-ins:\n" + compilerOutput.toString(StandardCharsets.UTF_8));
        return new URLClassLoader(new URL[] {classDir.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
    }

}
