package com.otectus.arsnspells.mixin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-30 build-time verification of required Ars Nouveau mixin targets & descriptors against the
 * actual Ars JAR on the classpath, plus explicit optional mixin gating across dependency layouts.
 */
class ArsMixinTargetContractTest {

    private static final String MIXIN_DESC = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String SHADOW_DESC = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String INVOKER_DESC = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final Set<String> INJECTOR_DESCS = Set.of(
        "Lorg/spongepowered/asm/mixin/injection/Inject;",
        "Lorg/spongepowered/asm/mixin/injection/Redirect;",
        "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;",
        "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;"
    );

    @Test
    void requiredArsMixinsTargetRealClasspathClassesAndDescriptorsAndAreNeverSuppressed() throws Exception {
        JsonObject config = readJsonResource("ars_n_spells.mixins.json");
        assertTrue(config.get("required").getAsBoolean(), "ars_n_spells.mixins.json must be required=true");
        String pkg = config.get("package").getAsString();

        // Even on an empty optional probe, required Ars mixins must never be suppressed.
        ArsNSpellsMixinPlugin emptyPlugin = new ArsNSpellsMixinPlugin();
        emptyPlugin.loadWithProbeForTesting(path -> false);

        List<String> requiredMixins = new ArrayList<>();
        collectStrings(config.getAsJsonArray("mixins"), requiredMixins);
        collectStrings(config.getAsJsonArray("client"), requiredMixins);
        assertFalse(requiredMixins.isEmpty());

        for (String rel : requiredMixins) {
            String mixinFqn = pkg + "." + rel;
            assertTrue(emptyPlugin.shouldApplyMixin("ignored", mixinFqn),
                "Required Ars mixin " + mixinFqn + " must never be suppressed by ArsNSpellsMixinPlugin");

            ClassNode mixinNode = readClassNode(mixinFqn.replace('.', '/'));
            List<String> targets = extractMixinTargetInternalNames(mixinNode);
            assertFalse(targets.isEmpty(), "Mixin " + mixinFqn + " has no @Mixin target");

            for (String targetInternal : targets) {
                ClassNode targetNode = readClassNode(targetInternal);
                assertNotNull(targetNode, "Required target class missing from classpath: " + targetInternal + " (for " + mixinFqn + ")");
                verifyShadowsAndInjectors(mixinFqn, mixinNode, targetNode);
            }
        }
    }

    @Test
    void optionalPluginGatesMatchActualTargetsAcrossDependencyLayouts() throws Exception {
        JsonObject compat = readJsonResource("ars_n_spells.compat.mixins.json");
        assertFalse(compat.get("required").getAsBoolean());
        String pkg = compat.get("package").getAsString();

        // 1. No optional mods present (only Ars present).
        Set<String> arsOnly = Set.of(
            "com/hollingsworth/arsnouveau/common/capability/ManaCapEvents.class",
            "com/hollingsworth/arsnouveau/client/gui/buttons/ItemButton.class",
            "com/hollingsworth/arsnouveau/client/gui/book/GlyphUnlockMenu.class"
        );
        ArsNSpellsMixinPlugin noIrons = new ArsNSpellsMixinPlugin();
        noIrons.loadWithProbeForTesting(arsOnly::contains);

        List<String> compatMixins = new ArrayList<>();
        collectStrings(compat.getAsJsonArray("mixins"), compatMixins);
        collectStrings(compat.getAsJsonArray("client"), compatMixins);

        for (String rel : compatMixins) {
            String fqn = pkg + "." + rel;
            if (rel.equals("ars.MixinItemButtonIngredientTooltip")) {
                assertTrue(noIrons.shouldApplyMixin("", fqn), "ItemButton tooltip mixin should apply when Ars ItemButton exists");
            } else {
                assertFalse(noIrons.shouldApplyMixin("", fqn),
                    "Optional mixin " + fqn + " must NOT apply when Iron's/Covenant/addons are absent");
            }
        }

        // 2. Iron's 3.15.0 (no RaycastBuilder) vs 3.16.x (with RaycastBuilder).
        Set<String> irons315 = new HashSet<>(arsOnly);
        irons315.add("io/redspace/ironsspellbooks/api/spells/AbstractSpell.class");
        irons315.add("io/redspace/ironsspellbooks/api/magic/MagicData.class");
        irons315.add("io/redspace/ironsspellbooks/api/util/Utils.class");
        ArsNSpellsMixinPlugin plugin315 = new ArsNSpellsMixinPlugin();
        plugin315.loadWithProbeForTesting(irons315::contains);
        assertTrue(plugin315.shouldApplyMixin("", pkg + ".irons.MixinIronsAimHelpers"));
        assertFalse(plugin315.shouldApplyMixin("", pkg + ".irons.MixinIronsRaycastBuilder"),
            "RaycastBuilder mixin must be disabled on Iron's 3.15.0 without RaycastBuilder.class");

        Set<String> irons316 = new HashSet<>(irons315);
        irons316.add("io/redspace/ironsspellbooks/api/util/RaycastBuilder.class");
        ArsNSpellsMixinPlugin plugin316 = new ArsNSpellsMixinPlugin();
        plugin316.loadWithProbeForTesting(irons316::contains);
        assertTrue(plugin316.shouldApplyMixin("", pkg + ".irons.MixinIronsAimHelpers"));
        assertTrue(plugin316.shouldApplyMixin("", pkg + ".irons.MixinIronsRaycastBuilder"),
            "RaycastBuilder mixin must be enabled when RaycastBuilder.class is present");
    }

    private static void verifyShadowsAndInjectors(String mixinFqn, ClassNode mixinNode, ClassNode targetNode) throws Exception {
        Set<String> hierarchyFields = new HashSet<>();
        Set<String> hierarchyMethods = new HashSet<>();
        Set<String> hierarchyMethodDescriptors = new HashSet<>();
        collectHierarchyMembers(targetNode, hierarchyFields, hierarchyMethods, hierarchyMethodDescriptors);

        for (FieldNode field : mixinNode.fields) {
            if (hasAnnotation(field.visibleAnnotations, SHADOW_DESC) || hasAnnotation(field.invisibleAnnotations, SHADOW_DESC)) {
                assertTrue(hierarchyFields.contains(field.name),
                    mixinFqn + " @Shadow field '" + field.name + "' not found on " + targetNode.name);
            }
        }

        for (MethodNode method : mixinNode.methods) {
            AnnotationNode invoker = findAnnotation(method, INVOKER_DESC);
            if (invoker != null) {
                String targetName = getStringAttr(invoker, "value");
                if (targetName != null && !targetName.isEmpty()) {
                    assertTrue(hierarchyMethods.contains(targetName),
                        mixinFqn + " @Invoker '" + targetName + "' not found on " + targetNode.name);
                }
            }
            for (String desc : INJECTOR_DESCS) {
                AnnotationNode inj = findAnnotation(method, desc);
                if (inj == null) continue;
                List<String> targets = getStringListAttr(inj, "method");
                assertFalse(targets.isEmpty(), mixinFqn + "." + method.name + " has empty injector method list");
                boolean matchedAny = false;
                for (String spec : targets) {
                    if (matchesMethodSpec(spec, hierarchyMethods, hierarchyMethodDescriptors)) {
                        matchedAny = true;
                        break;
                    }
                }
                assertTrue(matchedAny,
                    mixinFqn + "." + method.name + " targets " + targets + " none of which exist on " + targetNode.name);
            }
        }
    }

    private static boolean matchesMethodSpec(String spec, Set<String> names, Set<String> nameAndDesc) {
        int paren = spec.indexOf('(');
        if (paren < 0) {
            return names.contains(spec);
        }
        return nameAndDesc.contains(spec);
    }

    private static void collectHierarchyMembers(
            ClassNode node,
            Set<String> fields,
            Set<String> methodNames,
            Set<String> methodDescriptors) throws Exception {
        for (ClassNode cur = node; cur != null; ) {
            for (FieldNode f : cur.fields) {
                fields.add(f.name);
            }
            for (MethodNode m : cur.methods) {
                methodNames.add(m.name);
                methodDescriptors.add(m.name + m.desc);
            }
            if (cur.superName == null || cur.superName.equals("java/lang/Object")) {
                break;
            }
            cur = readClassNode(cur.superName);
        }
    }

    private static List<String> extractMixinTargetInternalNames(ClassNode mixinNode) {
        AnnotationNode ann = findAnnotation(mixinNode.visibleAnnotations, mixinNode.invisibleAnnotations, MIXIN_DESC);
        assertNotNull(ann, "Missing @Mixin on " + mixinNode.name);
        List<String> out = new ArrayList<>();
        if (ann.values != null) {
            for (int i = 0; i < ann.values.size(); i += 2) {
                String key = (String) ann.values.get(i);
                Object val = ann.values.get(i + 1);
                if ("value".equals(key) && val instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Type t) out.add(t.getInternalName());
                    }
                } else if ("targets".equals(key) && val instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof String s) out.add(s.replace('.', '/'));
                    }
                }
            }
        }
        return out;
    }

    private static ClassNode readClassNode(String internalName) throws Exception {
        try (InputStream in = ArsMixinTargetContractTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            if (in == null) return null;
            ClassReader reader = new ClassReader(in);
            ClassNode node = new ClassNode();
            reader.accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static JsonObject readJsonResource(String resource) throws Exception {
        try (InputStream in = ArsMixinTargetContractTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing resource " + resource);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static void collectStrings(JsonArray arr, List<String> dest) {
        if (arr == null) return;
        for (JsonElement el : arr) {
            dest.add(el.getAsString());
        }
    }

    private static boolean hasAnnotation(List<AnnotationNode> list, String desc) {
        if (list == null) return false;
        for (AnnotationNode n : list) {
            if (desc.equals(n.desc)) return true;
        }
        return false;
    }

    private static AnnotationNode findAnnotation(MethodNode method, String desc) {
        return findAnnotation(method.visibleAnnotations, method.invisibleAnnotations, desc);
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> vis, List<AnnotationNode> invis, String desc) {
        if (vis != null) {
            for (AnnotationNode n : vis) if (desc.equals(n.desc)) return n;
        }
        if (invis != null) {
            for (AnnotationNode n : invis) if (desc.equals(n.desc)) return n;
        }
        return null;
    }

    private static String getStringAttr(AnnotationNode ann, String key) {
        if (ann.values == null) return null;
        for (int i = 0; i < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i)) && ann.values.get(i + 1) instanceof String s) {
                return s;
            }
        }
        return null;
    }

    private static List<String> getStringListAttr(AnnotationNode ann, String key) {
        List<String> result = new ArrayList<>();
        if (ann.values == null) return result;
        for (int i = 0; i < ann.values.size(); i += 2) {
            if (key.equals(ann.values.get(i))) {
                Object val = ann.values.get(i + 1);
                if (val instanceof String s) {
                    result.add(s);
                } else if (val instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof String s) result.add(s);
                    }
                }
            }
        }
        return result;
    }
}
