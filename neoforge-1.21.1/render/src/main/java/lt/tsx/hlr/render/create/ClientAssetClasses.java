package lt.tsx.hlr.render.create;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import net.neoforged.neoforgespi.language.IModInfo;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.slf4j.Logger;

// A partial model or sprite shift first made after resources have loaded stays empty, and mods make theirs from client-only setup.
final class ClientAssetClasses {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<String> ASSET_FACTORIES = List.of(
        "dev/engine_room/flywheel/lib/model/baked/PartialModel.of",
        "com/simibubi/create/foundation/block/connected/CTSpriteShifter.getCT",
        "net/createmod/catnip/render/SpriteShifter.get"
    );

    private ClientAssetClasses() {
    }

    static void initialise(IModInfo mod) {
        Path root = mod.getOwningFile().getFile().getSecureJar().getRootPath();
        try (Stream<Path> files = Files.walk(root)) {
            files.map(root::relativize).map(Path::toString)
                .filter(file -> file.endsWith(".class") && !file.contains("mixin") && !file.startsWith("META-INF"))
                .filter(file -> makesAssetsWhenInitialised(root.resolve(file)))
                .forEach(file -> initialise(file.substring(0, file.length() - ".class".length()).replace('/', '.')));
        } catch (IOException e) {
            LOGGER.error("Could not look for the client assets of {}", mod.getModId(), e);
        }
    }

    private static boolean makesAssetsWhenInitialised(Path file) {
        boolean[] initialiser = new boolean[1];
        boolean[] factory = new boolean[1];
        try (InputStream bytes = Files.newInputStream(file)) {
            new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                    if (name.equals("<clinit>")) initialiser[0] = true;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override
                        public void visitMethodInsn(int opcode, String owner, String method, String methodDescriptor, boolean isInterface) {
                            if (ASSET_FACTORIES.contains(owner + "." + method)) factory[0] = true;
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        } catch (IOException e) {
            LOGGER.error("Could not read {}", file, e);
        }
        return initialiser[0] && factory[0];
    }

    private static void initialise(String type) {
        try {
            Class.forName(type, true, ClientAssetClasses.class.getClassLoader());
        } catch (ClassNotFoundException | RuntimeException | LinkageError e) {
            LOGGER.warn("Could not initialise {}; level views may draw it without some of its models", type, e);
        }
    }
}
