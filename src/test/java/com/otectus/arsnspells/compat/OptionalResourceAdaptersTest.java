package com.otectus.arsnspells.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ANS-14 regression tests for optional resource adapter isolation (Blood Magic, Nature's Aura,
 * and client-only Covenant HUD). Verifies no-init probing, LinkageError containment, signature
 * verification, one-time warnings, physical-client gating, and unknown-debit non-retry behavior.
 */
class OptionalResourceAdaptersTest {

    @AfterEach
    void cleanup() {
        SanctifiedLegacyCompat.setBloodMagicAdapterForTesting(null);
        SanctifiedLegacyCompat.clearWarnedAdapterFailuresForTesting();
    }

    @Test
    void bloodMagicProbeRejectsMissingClassesAndWarnsOncePerProviderCapability() {
        ClassLoader empty = new IsolatedLoader(Map.of(), Map.of());
        assertNull(SanctifiedLegacyCompat.probeBloodMagicAdapter(empty, "3.3.3-test"));
        assertEquals(1, SanctifiedLegacyCompat.warnedAdapterFailureCountForTesting());
        // Repeated probe for the same (provider, version, capability) does not re-warn.
        assertNull(SanctifiedLegacyCompat.probeBloodMagicAdapter(empty, "3.3.3-test"));
        assertEquals(1, SanctifiedLegacyCompat.warnedAdapterFailureCountForTesting());
    }

    @Test
    void bloodMagicProbeContainsLinkageErrorWithoutEscaping() {
        ClassLoader broken = new IsolatedLoader(
            Map.of(),
            Map.of("wayoftime.bloodmagic.util.helper.NetworkHelper", new NoClassDefFoundError("missing/TransitiveDep"))
        );
        assertNull(SanctifiedLegacyCompat.probeBloodMagicAdapter(broken, "3.3.3-linkage"));
        assertEquals(1, SanctifiedLegacyCompat.warnedAdapterFailureCountForTesting());
    }

    @Test
    void bloodMagicProbeRejectsIncompatibleSyphonReturnTypeWithoutPartialPublication() {
        Map<String, byte[]> classes = new HashMap<>();
        classes.put("wayoftime.bloodmagic.core.data.SoulNetwork", buildSoulNetworkBytes("()I", "(I)V", "(I)V"));
        classes.put("wayoftime.bloodmagic.util.helper.NetworkHelper", buildNetworkHelperBytes(false));
        ClassLoader loader = new IsolatedLoader(classes, Map.of());

        assertNull(SanctifiedLegacyCompat.probeBloodMagicAdapter(loader, "3.3.3-bad-sig"));
        assertEquals(1, SanctifiedLegacyCompat.warnedAdapterFailureCountForTesting());
    }

    @Test
    void bloodMagicProbeVerifiesValidAdapterWithoutRunningStaticInitializers() {
        Map<String, byte[]> classes = new HashMap<>();
        // Both classes throw AssertionError inside <clinit>; probing must NOT trigger initialization.
        classes.put("wayoftime.bloodmagic.core.data.SoulNetwork",
            buildSoulNetworkBytesWithFailingClinit("()I", "(I)Lwayoftime/bloodmagic/core/data/SoulNetwork;", "(I)I"));
        classes.put("wayoftime.bloodmagic.util.helper.NetworkHelper", buildNetworkHelperBytes(true));
        ClassLoader loader = new IsolatedLoader(classes, Map.of());

        SanctifiedLegacyCompat.BloodMagicAdapter adapter =
            SanctifiedLegacyCompat.probeBloodMagicAdapter(loader, "3.3.3-ok");
        assertNotNull(adapter, "Valid Blood Magic signatures must produce an immutable adapter without running <clinit>");
        assertNotNull(adapter.getSoulNetwork());
        assertNotNull(adapter.getCurrentEssence());
        assertNotNull(adapter.setCurrentEssence());
        assertNotNull(adapter.syphon());
    }

    @Test
    void naturesAuraProbeContainsLinkageErrorAndRejectsPartialApi() {
        ClassLoader linkageLoader = new IsolatedLoader(
            Map.of(),
            Map.of("de.ellpeck.naturesaura.api.aura.chunk.IAuraChunk", new LinkageError("incompatible naturesaura"))
        );
        assertNull(SanctifiedLegacyCompat.probeNaturesAuraAdapter(linkageLoader, "39.4-linkage"));

        Map<String, byte[]> partial = Map.of(
            "de.ellpeck.naturesaura.api.aura.chunk.IAuraChunk", buildPartialAuraChunkBytes()
        );
        assertNull(SanctifiedLegacyCompat.probeNaturesAuraAdapter(new IsolatedLoader(partial, Map.of()), "39.4-partial"));
    }

    @Test
    void naturesAuraProbeVerifiesCompleteSignatureSet() {
        Map<String, byte[]> full = Map.of(
            "de.ellpeck.naturesaura.api.aura.chunk.IAuraChunk", buildCompleteAuraChunkBytes()
        );
        SanctifiedLegacyCompat.NaturesAuraAdapter adapter =
            SanctifiedLegacyCompat.probeNaturesAuraAdapter(new IsolatedLoader(full, Map.of()), "39.4-ok");
        assertNotNull(adapter);
        assertNotNull(adapter.getAuraChunk());
        assertNotNull(adapter.getHighestSpot());
        assertNotNull(adapter.triangulateAuraInArea());
        assertNotNull(adapter.drainAura());
        assertNotNull(adapter.storeAura());
        assertNotNull(adapter.getDrainSpot());
    }

    @Test
    void covenantHudProbeRespectsPhysicalClientGate() {
        AtomicBoolean touchedLoader = new AtomicBoolean(false);
        ClassLoader spy = new ClassLoader(OptionalResourceAdaptersTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("net.llenzzz.covenant_of_the_seven.")) {
                    touchedLoader.set(true);
                }
                return super.loadClass(name, resolve);
            }
        };
        assertNull(SanctifiedLegacyCompat.probeCovenantHudAdapter(spy, "2.2.6", false));
        assertFalse(touchedLoader.get(), "Dedicated-server probe must never attempt to load Covenant client HUD class");
    }

    @Test
    void unknownBloodMagicDebitThrowsInsteadOfReturningFalseAndNeverRetries() throws Exception {
        AtomicInteger syphonCalls = new AtomicInteger();
        var adapter = new SanctifiedLegacyCompat.BloodMagicAdapter(
            FailingSoulNetwork.class.getMethod("getSoulNetwork", UUID.class),
            FailingSoulNetwork.class.getMethod("getCurrentEssence"),
            FailingSoulNetwork.class.getMethod("setCurrentEssence", int.class),
            FailingSoulNetwork.class.getMethod("syphon", int.class)
        );
        FailingSoulNetwork.syphonCounter = syphonCalls;
        SanctifiedLegacyCompat.setBloodMagicAdapterForTesting(adapter);

        assertThrows(IllegalStateException.class,
            () -> SanctifiedLegacyCompat.transactionDebitBloodMagicLP(UUID.randomUUID(), 50));
        assertEquals(1, syphonCalls.get(), "Failed syphon must throw as unknown status without retrying");
    }

    @Test
    void lpSourcePolicyRefusesBloodMagicOnlyWhenUnavailableWithoutHealthFallback() {
        assertEquals(LpSourcePolicy.Source.UNAVAILABLE,
            LpSourcePolicy.select("BLOOD_MAGIC_ONLY", false, 0, 100));
        assertEquals(0.0d,
            LpSourcePolicy.available("BLOOD_MAGIC_ONLY", false, 0, 190.0d));
    }

    public static final class FailingSoulNetwork {
        static AtomicInteger syphonCounter = new AtomicInteger();

        public static FailingSoulNetwork getSoulNetwork(UUID id) {
            return new FailingSoulNetwork();
        }

        public int getCurrentEssence() {
            return 500;
        }

        public FailingSoulNetwork setCurrentEssence(int essence) {
            return this;
        }

        public int syphon(int amount) {
            syphonCounter.incrementAndGet();
            throw new LinkageError("simulated mid-debit linkage failure");
        }
    }

    private static final class IsolatedLoader extends ClassLoader {
        private final Map<String, byte[]> definitions;
        private final Map<String, Throwable> failures;

        IsolatedLoader(Map<String, byte[]> definitions, Map<String, Throwable> failures) {
            super(OptionalResourceAdaptersTest.class.getClassLoader());
            this.definitions = definitions;
            this.failures = failures;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (failures.containsKey(name)) {
                Throwable t = failures.get(name);
                if (t instanceof Error err) throw err;
                if (t instanceof RuntimeException re) throw re;
                throw new ClassNotFoundException(name, t);
            }
            if (definitions.containsKey(name)) {
                Class<?> existing = findLoadedClass(name);
                if (existing != null) return existing;
                byte[] bytes = definitions.get(name);
                return defineClass(name, bytes, 0, bytes.length);
            }
            if (name.startsWith("wayoftime.bloodmagic.") || name.startsWith("de.ellpeck.naturesaura.")
                || name.startsWith("net.llenzzz.covenant_of_the_seven.")) {
                throw new ClassNotFoundException(name);
            }
            return super.loadClass(name, resolve);
        }
    }

    private static byte[] buildSoulNetworkBytes(String getEssenceDesc, String setEssenceDesc, String syphonDesc) {
        return buildSoulNetworkBytesInternal(getEssenceDesc, setEssenceDesc, syphonDesc, false);
    }

    private static byte[] buildSoulNetworkBytesWithFailingClinit(String getEssenceDesc, String setEssenceDesc, String syphonDesc) {
        return buildSoulNetworkBytesInternal(getEssenceDesc, setEssenceDesc, syphonDesc, true);
    }

    private static byte[] buildSoulNetworkBytesInternal(String getEssenceDesc, String setEssenceDesc, String syphonDesc, boolean failClinit) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "wayoftime/bloodmagic/core/data/SoulNetwork", null, "java/lang/Object", null);
        if (failClinit) addFailingClinit(cw);
        addStubMethod(cw, Opcodes.ACC_PUBLIC, "getCurrentEssence", getEssenceDesc);
        addStubMethod(cw, Opcodes.ACC_PUBLIC, "setCurrentEssence", setEssenceDesc);
        addStubMethod(cw, Opcodes.ACC_PUBLIC, "syphon", syphonDesc);
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildNetworkHelperBytes(boolean failClinit) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "wayoftime/bloodmagic/util/helper/NetworkHelper", null, "java/lang/Object", null);
        if (failClinit) addFailingClinit(cw);
        addStubMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getSoulNetwork",
            "(Ljava/util/UUID;)Lwayoftime/bloodmagic/core/data/SoulNetwork;");
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildPartialAuraChunkBytes() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        String lvl = "L" + Level.class.getName().replace('.', '/') + ";";
        String pos = "L" + BlockPos.class.getName().replace('.', '/') + ";";
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
            "de/ellpeck/naturesaura/api/aura/chunk/IAuraChunk", null, "java/lang/Object", null);
        addStubMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getAuraChunk",
            "(" + lvl + pos + ")Lde/ellpeck/naturesaura/api/aura/chunk/IAuraChunk;");
        // Intentionally missing storeAura / drainAura / getHighestSpot / triangulateAuraInArea / getDrainSpot.
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildCompleteAuraChunkBytes() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES);
        String lvl = "L" + Level.class.getName().replace('.', '/') + ";";
        String pos = "L" + BlockPos.class.getName().replace('.', '/') + ";";
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
            "de/ellpeck/naturesaura/api/aura/chunk/IAuraChunk", null, "java/lang/Object", null);
        addStubMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getAuraChunk",
            "(" + lvl + pos + ")Lde/ellpeck/naturesaura/api/aura/chunk/IAuraChunk;");
        addStubMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getHighestSpot",
            "(" + lvl + pos + "I" + pos + ")" + pos);
        addStubMethod(cw, Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "triangulateAuraInArea",
            "(" + lvl + pos + "I)I");
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "drainAura", "(" + pos + "I)I", null, null).visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "storeAura", "(" + pos + "I)I", null, null).visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "getDrainSpot", "(" + pos + ")I", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void addFailingClinit(ClassWriter cw) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        mv.visitCode();
        mv.visitTypeInsn(Opcodes.NEW, "java/lang/AssertionError");
        mv.visitInsn(Opcodes.DUP);
        mv.visitLdcInsn("static initializer must not run during probe");
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/AssertionError", "<init>", "(Ljava/lang/Object;)V", false);
        mv.visitInsn(Opcodes.ATHROW);
        mv.visitMaxs(3, 0);
        mv.visitEnd();
    }

    private static void addStubMethod(ClassWriter cw, int access, String name, String desc) {
        MethodVisitor mv = cw.visitMethod(access, name, desc, null, null);
        mv.visitCode();
        if (desc.endsWith(")V")) {
            mv.visitInsn(Opcodes.RETURN);
        } else if (desc.endsWith(")I")) {
            mv.visitInsn(Opcodes.ICONST_0);
            mv.visitInsn(Opcodes.IRETURN);
        } else {
            mv.visitInsn(Opcodes.ACONST_NULL);
            mv.visitInsn(Opcodes.ARETURN);
        }
        mv.visitMaxs(1, 5);
        mv.visitEnd();
    }
}
