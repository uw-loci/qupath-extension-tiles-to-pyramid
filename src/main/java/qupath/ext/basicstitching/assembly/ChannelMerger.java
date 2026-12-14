package qupath.ext.basicstitching.assembly;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import qupath.ext.basicstitching.config.StitchingConfig;
import qupath.lib.images.servers.ImageServer;
import qupath.lib.images.servers.ImageServers;

/**
 * Merges N single-channel (or compatible multi-channel) stitched pyramids
 * into one multichannel pyramidal OME-TIFF. Used as a post-step after
 * {@link qupath.ext.basicstitching.workflow.StitchingWorkflow} has produced
 * one stitched output per channel, to yield a single image the QuPath
 * project can open as a multi-channel dataset without manual concatenation.
 *
 * <p>All inputs must share the same pixel dimensions, pixel type, and
 * pyramid structure -- that's the normal outcome when they come from the
 * same {@code TileConfiguration.txt} and the same acquisition's per-channel
 * subdirectories. The output channel names default to the file basenames
 * but can be supplied explicitly.
 *
 * <p>On success the source per-channel files can optionally be deleted
 * (the default: keep them, so the user can inspect each channel individually
 * if needed). Most of the heavy lifting is done by {@link ChannelMergeImageServer}
 * and {@link PyramidImageWriter} -- this class is just the glue that opens
 * inputs, validates, and calls the writer.
 */
public class ChannelMerger {

    private static final Logger logger = LoggerFactory.getLogger(ChannelMerger.class);

    private ChannelMerger() {}

    /**
     * Merge N single-channel pyramids into one multichannel pyramid.
     *
     * @param inputPaths      ordered list of per-channel pyramid files (OME-TIFF); must be non-empty
     * @param channelNames    display names for each channel in output order (same length as inputPaths).
     *                        Pass {@code null} to use the source files' own channel names
     * @param outputDirectory directory to write the merged output into
     * @param outputFilename  filename stem (no extension -- {@code .ome.tif} is appended)
     * @param compression     compression type (e.g. {@code "LZW"})
     * @param outputFormat    output format (OME-TIFF or OME-ZARR)
     * @return absolute path to the merged output, or {@code null} on failure
     */
    public static String merge(
            List<String> inputPaths,
            List<String> channelNames,
            String outputDirectory,
            String outputFilename,
            String compression,
            StitchingConfig.OutputFormat outputFormat) {
        return merge(inputPaths, channelNames, null, outputDirectory, outputFilename, compression, outputFormat);
    }

    /**
     * Merge N single-channel pyramids into one multichannel pyramid with explicit channel colors.
     *
     * @param inputPaths      ordered list of per-channel pyramid files (OME-TIFF); must be non-empty
     * @param channelNames    display names for each channel in output order (same length as inputPaths).
     *                        Pass {@code null} to use the source files' own channel names
     * @param channelColors   packed ARGB colors for each channel, or {@code null} for source defaults
     * @param outputDirectory directory to write the merged output into
     * @param outputFilename  filename stem (no extension -- {@code .ome.tif} is appended)
     * @param compression     compression type (e.g. {@code "LZW"})
     * @param outputFormat    output format (OME-TIFF or OME-ZARR)
     * @return absolute path to the merged output, or {@code null} on failure
     * @throws IllegalArgumentException when an input is missing or cannot be opened (the message names
     *     it), or the inputs differ in size or pixel type; nothing is written
     */
    public static String merge(
            List<String> inputPaths,
            List<String> channelNames,
            List<Integer> channelColors,
            String outputDirectory,
            String outputFilename,
            String compression,
            StitchingConfig.OutputFormat outputFormat) {
        return merge(
                inputPaths,
                channelNames,
                channelColors,
                outputDirectory,
                outputFilename,
                compression,
                outputFormat,
                null);
    }

    /**
     * As {@link #merge(List, List, List, String, String, String, StitchingConfig.OutputFormat)},
     * reporting how much of the merged image has been written.
     *
     * @param progress receives the fraction written, 0 to 1; may be null
     */
    public static String merge(
            List<String> inputPaths,
            List<String> channelNames,
            List<Integer> channelColors,
            String outputDirectory,
            String outputFilename,
            String compression,
            StitchingConfig.OutputFormat outputFormat,
            java.util.function.Consumer<Double> progress) {
        if (inputPaths == null || inputPaths.isEmpty()) {
            logger.warn("ChannelMerger.merge called with no input paths");
            return null;
        }
        if (outputDirectory == null || outputFilename == null) {
            logger.warn("ChannelMerger.merge called with null output directory or filename");
            return null;
        }
        if (channelNames != null && channelNames.size() != inputPaths.size()) {
            logger.warn(
                    "ChannelMerger: channelNames size ({}) does not match inputPaths size ({}); "
                            + "channel names will fall back to source server defaults",
                    channelNames.size(),
                    inputPaths.size());
            channelNames = null;
        }

        // Open each source as an ImageServer
        List<ImageServer<java.awt.image.BufferedImage>> sources = new ArrayList<>();
        try {
            for (String path : inputPaths) {
                Path p = Paths.get(path);
                if (!Files.exists(p)) {
                    logger.error("ChannelMerger: input file not found, nothing merged: {}", p);
                    throw new IllegalArgumentException("Channel image not found, so nothing was merged: " + p);
                }
                try {
                    ImageServer<java.awt.image.BufferedImage> server = ImageServers.buildServer(p.toUri());
                    sources.add(server);
                    logger.debug(
                            "ChannelMerger: opened source {} ({}x{}, {} channels, {} resolutions)",
                            p.getFileName(),
                            server.getWidth(),
                            server.getHeight(),
                            server.nChannels(),
                            server.nResolutions());
                } catch (IOException e) {
                    logger.error("ChannelMerger: failed to open source {}, nothing merged", p, e);
                    throw new IllegalArgumentException(
                            "Channel image could not be opened, so nothing was merged: " + p + " (" + e.getMessage()
                                    + ")",
                            e);
                }
            }

            if (sources.size() < 2) {
                logger.warn("ChannelMerger: need at least 2 sources to merge, got {}. Skipping merge.", sources.size());
                return null;
            }

            ChannelMergeImageServer merged = new ChannelMergeImageServer(sources, channelNames, channelColors);
            logger.info(
                    "ChannelMerger: merging {} sources into {} (total channels: {})",
                    sources.size(),
                    outputFilename,
                    merged.nChannels());

            List<String> warnings = new ArrayList<>();
            String outPath = PyramidImageWriter.write(
                    merged, outputDirectory, outputFilename, compression, 1.0, outputFormat, progress, warnings::add);

            if (outPath != null) {
                logger.info("ChannelMerger: merge succeeded -> {}", outPath);
                writeMergeRecord(Paths.get(outPath), inputPaths, channelNames, compression, outputFormat, warnings);
            } else {
                logger.error("ChannelMerger: PyramidImageWriter returned null -- merge failed");
            }
            return outPath;
        } finally {
            // Close source servers even if we returned early or threw
            for (ImageServer<java.awt.image.BufferedImage> s : sources) {
                try {
                    s.close();
                } catch (Exception e) {
                    logger.debug("ChannelMerger: error closing source: {}", e.getMessage());
                }
            }
        }
    }

    /**
     * Record beside the merged image: which per-channel images went in, in channel order, followed
     * by each input's own record verbatim, so the merged file carries how every channel was
     * stitched.
     */
    private static void writeMergeRecord(
            Path merged,
            List<String> inputPaths,
            List<String> channelNames,
            String compression,
            StitchingConfig.OutputFormat outputFormat,
            List<String> warnings) {
        java.util.Map<String, String> image = new java.util.LinkedHashMap<>();
        image.put("file", merged.toString());
        image.put("written", java.time.OffsetDateTime.now().withNano(0).toString());
        java.util.Map<String, String> merge = new java.util.LinkedHashMap<>();
        merge.put("method", "channel merge of separately stitched single-channel images");
        for (int i = 0; i < inputPaths.size(); i++) {
            String name = channelNames != null && i < channelNames.size() ? channelNames.get(i) : "channel " + i;
            merge.put("channel " + i + " (" + name + ")", inputPaths.get(i));
        }
        merge.put("output format", String.valueOf(outputFormat));
        merge.put("compression", compression);
        List<qupath.ext.basicstitching.workflow.StitchInfoFile.Section> sections = new ArrayList<>();
        sections.add(qupath.ext.basicstitching.workflow.StitchInfoFile.Section.of("image", image));
        sections.add(new qupath.ext.basicstitching.workflow.StitchInfoFile.Section(
                "channel merge",
                merge,
                warnings.stream().map(w -> "warning: " + w).toList()));
        for (int i = 0; i < inputPaths.size(); i++) {
            List<String> lines = qupath.ext.basicstitching.workflow.StitchInfoFile.read(Paths.get(inputPaths.get(i)));
            if (!lines.isEmpty()) {
                // Indented so the source's own [headings] stay readable but are not taken for
                // this file's sections.
                sections.add(new qupath.ext.basicstitching.workflow.StitchInfoFile.Section(
                        "source channel " + i + " record",
                        java.util.Map.of(),
                        lines.stream().map(l -> "    " + l).toList()));
            }
        }
        qupath.ext.basicstitching.workflow.StitchInfoFile.write(merged, sections);
    }
}
