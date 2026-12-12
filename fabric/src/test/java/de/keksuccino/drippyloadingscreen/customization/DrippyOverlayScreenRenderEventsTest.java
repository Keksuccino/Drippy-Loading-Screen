package de.keksuccino.drippyloadingscreen.customization;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/**
 * FancyMenu fires the background event of every screen (and so of Drippy's overlay screen) inside {@code Screen#render}, right after the screen
 * rendered its background. Drippy must not fire it itself too, or the background of the loading screen's layout gets rendered twice per frame.
 */
class DrippyOverlayScreenRenderEventsTest {

    private static final String SCREEN_WRAPPER = "render";
    private static final String SCREEN_WRAPPER_CALL = "Lnet/minecraft/client/gui/screens/Screen;" + SCREEN_WRAPPER + "(Lnet/minecraft/client/gui/GuiGraphics;IIF)V";
    private static final String BACKGROUND_CALL = "Lnet/minecraft/client/gui/screens/Screen;renderBackground(Lnet/minecraft/client/gui/GuiGraphics;IIF)V";

    private static final String FANCYMENU_SCREEN_MIXIN = "de/keksuccino/fancymenu/mixin/mixins/common/client/MixinScreen";
    private static final String OVERLAY_SCREEN = "de/keksuccino/drippyloadingscreen/customization/DrippyOverlayScreen";
    private static final String BACKGROUND_EVENT = "de/keksuccino/fancymenu/events/screen/RenderedScreenBackgroundEvent";

    @Test
    void fancyMenuFiresTheBackgroundEventAfterTheScreenBackground() throws IOException {
        MethodNode handler = fancyMenuWrapperOf(BACKGROUND_CALL);
        assertTrue(creates(handler, BACKGROUND_EVENT));
    }

    @Test
    void overlayScreenDoesNotFireTheBackgroundEventItself() throws IOException {
        assertFalse(createsAnywhere(readClass(OVERLAY_SCREEN), BACKGROUND_EVENT));
    }

    @Test
    void overlayScreenRendersItsBackgroundThroughTheMethodFancyMenuHooks() throws IOException {
        ClassNode screen = readClass(OVERLAY_SCREEN);
        MethodNode render = screen.methods.stream().filter(m -> m.name.equals(SCREEN_WRAPPER) && SCREEN_WRAPPER_CALL.endsWith(m.name + m.desc)).findFirst().orElseThrow();
        boolean callsSuper = false;
        for (AbstractInsnNode instruction : render.instructions) {
            if ((instruction instanceof MethodInsnNode call) && (call.getOpcode() == org.objectweb.asm.Opcodes.INVOKESPECIAL) && SCREEN_WRAPPER_CALL.equals("L" + call.owner + ";" + call.name + call.desc)) callsSuper = true;
        }
        assertTrue(callsSuper);
    }

    /**
     * The handler of FancyMenu's screen mixin that wraps the given call inside {@link #SCREEN_WRAPPER}, including the lambdas it creates.
     */
    private static MethodNode fancyMenuWrapperOf(String wrappedCall) throws IOException {
        ClassNode mixin = readClass(FANCYMENU_SCREEN_MIXIN);
        for (MethodNode method : mixin.methods) {
            if (method.visibleAnnotations == null) continue;
            for (AnnotationNode annotation : method.visibleAnnotations) {
                if (!annotation.desc.endsWith("/WrapOperation;")) continue;
                List<?> targetMethods = (List<?>) annotationValue(annotation, "method");
                AnnotationNode at = (AnnotationNode) ((List<?>) annotationValue(annotation, "at")).getFirst();
                if (targetMethods.contains(SCREEN_WRAPPER) && wrappedCall.equals(annotationValue(at, "target"))) return withLambdas(mixin, method);
            }
        }
        throw new AssertionError("FancyMenu doesn't wrap " + wrappedCall + " in " + SCREEN_WRAPPER);
    }

    private static MethodNode withLambdas(ClassNode owner, MethodNode method) {
        MethodNode merged = new MethodNode();
        merged.instructions.add(method.instructions);
        for (AbstractInsnNode instruction : merged.instructions.toArray()) {
            if ((instruction instanceof InvokeDynamicInsnNode lambda) && (lambda.bsmArgs.length > 1) && (lambda.bsmArgs[1] instanceof Handle implementation) && implementation.getOwner().equals(owner.name)) {
                owner.methods.stream().filter(m -> m.name.equals(implementation.getName()) && m.desc.equals(implementation.getDesc())).forEach(m -> merged.instructions.add(m.instructions));
            }
        }
        return merged;
    }

    private static boolean createsAnywhere(ClassNode owner, String type) {
        return owner.methods.stream().anyMatch(method -> creates(method, type));
    }

    private static boolean creates(MethodNode method, String type) {
        for (AbstractInsnNode instruction : method.instructions) {
            if ((instruction instanceof TypeInsnNode newInstance) && (newInstance.getOpcode() == org.objectweb.asm.Opcodes.NEW) && newInstance.desc.equals(type)) return true;
        }
        return false;
    }

    private static Object annotationValue(AnnotationNode annotation, String name) {
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (name.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        throw new AssertionError("Missing annotation member: " + name);
    }

    private static ClassNode readClass(String name) throws IOException {
        try (InputStream stream = DrippyOverlayScreenRenderEventsTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(stream, name);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

}
