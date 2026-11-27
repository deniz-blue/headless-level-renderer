package blue.deniz.headlessrenderer;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.RegionFileVersion;
import org.jetbrains.annotations.Nullable;

final class RegionFolder {
    private static final int SECTOR_BYTES = 4096;
    private static final int EXTERNAL_CHUNK_FLAG = 128;

    private final Path folder;

    RegionFolder(Path folder) {
        this.folder = folder;
    }

    @Nullable CompoundTag readChunk(ChunkPos chunk) throws IOException {
        Path file = folder.resolve("r." + chunk.getRegionX() + "." + chunk.getRegionZ() + ".mca");
        if (!Files.isRegularFile(file)) return null;
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
            ByteBuffer location = ByteBuffer.allocate(4);
            channel.read(location, 4L * (chunk.getRegionLocalX() + chunk.getRegionLocalZ() * 32));
            int packed = location.flip().getInt();
            int firstSector = packed >>> 8;
            if (firstSector == 0) return null;
            ByteBuffer header = ByteBuffer.allocate(5);
            channel.read(header, (long) firstSector * SECTOR_BYTES);
            header.flip();
            int length = header.getInt();
            int compression = header.get() & 0xFF;
            InputStream raw;
            if ((compression & EXTERNAL_CHUNK_FLAG) != 0) {
                raw = Files.newInputStream(folder.resolve("c." + chunk.x + "." + chunk.z + ".mcc"));
                compression &= ~EXTERNAL_CHUNK_FLAG;
            } else {
                ByteBuffer body = ByteBuffer.allocate(length - 1);
                channel.read(body, (long) firstSector * SECTOR_BYTES + 5);
                raw = new ByteArrayInputStream(body.array());
            }
            RegionFileVersion version = RegionFileVersion.fromId(compression);
            if (version == null) throw new IOException("chunk " + chunk + " uses unknown compression " + compression);
            try (DataInputStream input = new DataInputStream(version.wrap(raw))) {
                return NbtIo.read(input);
            }
        }
    }
}
