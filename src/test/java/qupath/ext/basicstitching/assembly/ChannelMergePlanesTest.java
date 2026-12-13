package qupath.ext.basicstitching.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.awt.image.WritableRaster;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import qupath.lib.awt.common.BufferedImageTools;
import qupath.lib.images.servers.AbstractTileableImageServer;
import qupath.lib.images.servers.ImageChannel;
import qupath.lib.images.servers.ImageServerBuilder.ServerBuilder;
import qupath.lib.images.servers.ImageServerMetadata;
import qupath.lib.images.servers.PixelType;
import qupath.lib.images.servers.TileRequest;
import qupath.lib.regions.RegionRequest;

/** A merge whose sources have different numbers of z-slices. */
class ChannelMergePlanesTest {

    /** One uint16 channel whose value on plane z is {@code base + z}. */
    private static final class PlanesServer extends AbstractTileableImageServer {
        private final int base;
        private final ImageServerMetadata metadata;

        PlanesServer(String name, int nZ, int base) {
            this.base = base;
            this.metadata = new ImageServerMetadata.Builder(PlanesServer.class, name, 32, 32)
                    .pixelType(PixelType.UINT16)
                    .channels(List.of(ImageChannel.getInstance(name, ImageChannel.getDefaultChannelColor(0))))
                    .rgb(false)
                    .sizeZ(nZ)
                    .preferredTileSize(32, 32)
                    .levelsFromDownsamples(1.0)
                    .build();
        }

        @Override
        protected BufferedImage readTile(TileRequest t) {
            BufferedImage img =
                    BufferedImageTools.createImage(t.getTileWidth(), t.getTileHeight(), PixelType.UINT16, 1);
            WritableRaster r = img.getRaster();
            for (int y = 0; y < r.getHeight(); y++) {
                for (int x = 0; x < r.getWidth(); x++) {
                    r.setSample(x, y, 0, base + t.getZ());
                }
            }
            return img;
        }

        @Override
        protected ServerBuilder<BufferedImage> createServerBuilder() {
            return null;
        }

        @Override
        protected String createID() {
            return "planes-" + base;
        }

        @Override
        public Collection<URI> getURIs() {
            return List.of();
        }

        @Override
        public String getServerType() {
            return "planes";
        }

        @Override
        public ImageServerMetadata getOriginalMetadata() {
            return metadata;
        }
    }

    @Test
    void aPlaneOneSourceLacksIsZeroInItsChannels() throws Exception {
        try (var a = new PlanesServer("a", 3, 100);
                var b = new PlanesServer("b", 1, 200)) {
            var merged = new ChannelMergeImageServer(List.of(a, b), null);
            assertEquals(3, merged.nZSlices());
            BufferedImage z0 =
                    merged.readRegion(RegionRequest.createInstance(merged.getPath(), 1.0, 0, 0, 16, 16, 0, 0));
            assertEquals(100, z0.getRaster().getSample(4, 4, 0));
            assertEquals(200, z0.getRaster().getSample(4, 4, 1));
            BufferedImage z2 =
                    merged.readRegion(RegionRequest.createInstance(merged.getPath(), 1.0, 0, 0, 16, 16, 2, 0));
            assertNotNull(z2);
            assertEquals(16, z2.getWidth());
            assertEquals(102, z2.getRaster().getSample(4, 4, 0));
            assertEquals(0, z2.getRaster().getSample(4, 4, 1));
        }
    }
}
