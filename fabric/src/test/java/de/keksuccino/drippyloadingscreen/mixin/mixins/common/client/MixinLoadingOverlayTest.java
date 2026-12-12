package de.keksuccino.drippyloadingscreen.mixin.mixins.common.client;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class MixinLoadingOverlayTest {

    private static final String MIXIN = "de/keksuccino/drippyloadingscreen/mixin/mixins/common/client/MixinLoadingOverlay";
    private static final String LOADING_OVERLAY = "net/minecraft/client/gui/screens/LoadingOverlay";

    @Test
    void logoSuppressionTargetsTheCurrentMinecraftBlitCall() throws IOException {
        Injection injection = Injection.of(readClass(MIXIN), "cancelOriginalLogoRenderingDrippy", "/WrapWithCondition;");
        // Both halves of the vanilla logo must be intercepted, including the GuiPipeline parameter type.
        assertEquals(2, countCalls(injection.targetMethodIn(readClass(LOADING_OVERLAY)), injection.target()));
    }

    @Test
    void screenBehindTheOverlayGetsWrappedWhileItFadesIn() throws IOException {
        Injection injection = Injection.of(readClass(MIXIN), "wrap_extractRenderStateWithTooltipAndSubtitles_in_extractRenderState_Drippy", "/WrapOperation;");
        assertEquals(1, countCalls(injection.targetMethodIn(readClass(LOADING_OVERLAY)), injection.target()));
    }

    @Test
    void screenBehindTheOverlayGetsWrappedWhileItFadesOut() throws IOException {
        ClassNode overlay = readClass(LOADING_OVERLAY);
        Injection withoutMouse = Injection.of(readClass(MIXIN), "wrap_extractWithoutMouse_in_extractRenderState_Drippy", "/WrapOperation;");
        MethodNode extract = withoutMouse.targetMethodIn(overlay);
        assertEquals(1, countCalls(extract, withoutMouse.target()));
        // Vanilla extracts the screen in the lambda it gives to extractWithoutMouse, which the wrapped call runs
        MethodNode extraction = lambdaPassedTo(overlay, extract, withoutMouse.target());
        Injection screenExtraction = Injection.of(readClass(MIXIN), "wrap_extractRenderStateWithTooltipAndSubtitles_in_extractRenderState_Drippy", "/WrapOperation;");
        assertEquals(1, countCalls(extraction, screenExtraction.target()));
    }

    @Test
    void overlayCloseHookTargetsTheStepThatClosesTheOverlay() throws IOException {
        ClassNode overlay = readClass(LOADING_OVERLAY);
        Injection injection = Injection.of(readClass(MIXIN), "before_setOverlay_in_update_Drippy", "/Inject;");
        assertEquals(1, countCalls(injection.targetMethodIn(overlay), injection.target()));
        // The overlay only closes itself in one place, so no other method may call this
        int otherCalls = 0;
        for (MethodNode method : overlay.methods) {
            if (!method.name.equals(injection.method())) otherCalls += countCalls(method, injection.target());
        }
        assertEquals(0, otherCalls);
    }

    private static int countCalls(MethodNode method, String target) {
        int matches = 0;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && target.equals(callTarget(call))) matches++;
        }
        return matches;
    }

    private static MethodNode lambdaPassedTo(ClassNode owner, MethodNode method, String target) {
        InvokeDynamicInsnNode lastLambda = null;
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof InvokeDynamicInsnNode lambda) {
                lastLambda = lambda;
            } else if (instruction instanceof MethodInsnNode call && target.equals(callTarget(call))) {
                assertNotNull(lastLambda, "No lambda gets created before " + target);
                Handle implementation = (Handle) lastLambda.bsmArgs[1];
                assertEquals(owner.name, implementation.getOwner());
                return owner.methods.stream().filter(m -> m.name.equals(implementation.getName()) && m.desc.equals(implementation.getDesc())).findFirst().orElseThrow();
            }
        }
        throw new AssertionError("No call of " + target + " in " + method.name);
    }

    private static String callTarget(MethodInsnNode call) {
        return "L" + call.owner + ";" + call.name + call.desc;
    }

    private static Object annotationValue(AnnotationNode annotation, String name) {
        for (int i = 0; i < annotation.values.size(); i += 2) {
            if (name.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        }
        throw new AssertionError("Missing annotation member: " + name);
    }

    private static ClassNode readClass(String name) throws IOException {
        try (InputStream stream = MixinLoadingOverlayTest.class.getClassLoader().getResourceAsStream(name + ".class")) {
            assertNotNull(stream);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    /**
     * The target method and the first {@code At} target of an injection handler of the mixin.
     */
    private record Injection(String method, String target) {

        static Injection of(ClassNode mixin, String handlerName, String annotationSuffix) {
            MethodNode handler = mixin.methods.stream().filter(method -> method.name.equals(handlerName)).findFirst().orElseThrow();
            AnnotationNode injection = handler.visibleAnnotations.stream().filter(annotation -> annotation.desc.endsWith(annotationSuffix)).findFirst().orElseThrow();
            String method = (String) ((List<?>) annotationValue(injection, "method")).getFirst();
            AnnotationNode at = (AnnotationNode) ((List<?>) annotationValue(injection, "at")).getFirst();
            return new Injection(method, (String) annotationValue(at, "target"));
        }

        MethodNode targetMethodIn(ClassNode owner) {
            List<MethodNode> methods = owner.methods.stream().filter(m -> m.name.equals(this.method)).toList();
            assertEquals(1, methods.size(), "The injection must target exactly one method named " + this.method);
            return methods.getFirst();
        }

    }

}
