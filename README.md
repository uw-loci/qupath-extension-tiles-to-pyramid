# QuPath Tiles to Pyramid Extension

> **Part of the [QPSC (QuPath Scope Control)](https://github.com/uw-loci/qupath-extension-qpsc) system.**
> For complete installation and setup instructions, see the [QPSC Installation Guide](https://github.com/uw-loci/qupath-extension-qpsc/blob/main/documentation/INSTALLATION.md).

> **Upgrading from 0.7.10 or earlier? Repair your 16-bit images.** Versions 0.2.0 through
> 0.7.10 wrote every zoomed-out pyramid level of a 16-bit OME-TIFF with only 8 bits of data. Full
> resolution was correct, but the zoomed-out view and any analysis at a downsample were not. Fixed
> in 0.8.0; see the [CHANGELOG](CHANGELOG.md#080---2026-10-29). Stitch them again, or run
> [Rebuild pyramid levels](#rebuild-pyramid-levels) on the existing files.

Stitches a folder of microscope image tiles into one pyramidal whole-slide image that QuPath can
open. Point it at the folder, say how the tile positions are recorded, and it writes an OME-TIFF or
OME-Zarr beside the tiles.

It reads the tile positions from the acquisition's own records -- a `TileConfiguration.txt`,
coordinates in the filenames, Vectra metadata, or MicroManager metadata -- and can correct those
positions against the image content so the seams close. Memory is set by the chunk being written
rather than by the size of the mosaic, and past a point it stops growing altogether: 87, 169 and
279 megapixels all complete in the same 128 MB heap. Thousands of tiles stitch on an ordinary
machine.

## What it can stitch

- **Input:** a grid of 2D tile files (TIFF), positioned by `TileConfiguration.txt`, `filename[x,y]`
  coordinates in microns, Vectra metadata, or MicroManager metadata (MMStack, single-plane TIFF
  series from Micro-Manager 2 or 1.4, or NDTiff). One method per run.
- **Output:** a pyramidal `.ome.tif`, or an `.ome.zarr` directory (NGFF 0.4, Zarr v2), written
  beside the tiles, with a `.stitch-info.txt` record of how it was made.
- **Several folders at once:** stitch every sub-folder whose name contains some text, one output
  each -- one per channel, or one per polarization angle.
- **Channels:** single-channel folders can be merged into one multichannel image; RGB tiles stay
  RGB.
- **Z-stacks and time series:** from separate files per plane with the TileConfiguration.txt
  method, or from a MicroManager acquisition in any of its layouts. A MicroManager time series
  per position (e.g. SHG frames) can be averaged, and a z-stack max-projected, before stitching.
  See [Z-stacks and time series](#z-stacks-and-time-series).
- **Closing seams:** optional content-based registration measures where tiles really overlap and
  corrects their positions. See [Tile registration](#tile-registration).

## Requirements

- **QuPath**: Version 0.7.0 or greater
- **Java**: Java 21 (the runtime QuPath 0.7 ships with; the extension's bytecode targets Java 21). Java 25 is only needed to *build* from source, not to run
- **Memory**: Recommended 8GB+ RAM for large image datasets

## Installation

### Option 1: Download Release
1. Download the latest `.jar` file from the [Releases](../../releases) page
2. Copy the JAR file to your QuPath extensions directory:
   - **Windows**: `%USERPROFILE%/QuPath/extensions`
   - **macOS**: `~/QuPath/extensions`
   - **Linux**: `~/QuPath/extensions`
3. Restart QuPath

Alternatively, drag and drop the extension into QuPath.

### Option 2: Build from Source
```bash
git clone https://github.com/uw-loci/qupath-extension-tiles-to-pyramid.git
cd qupath-extension-tiles-to-pyramid
./gradlew shadowJar
# Copy build/libs/qupath-extension-tiles-to-pyramid-*-all.jar to your QuPath extensions directory
```
Developers of qpsc may want to also run the following to enable working with qpsc in IntelliJ.
```
./gradlew publishToMavenLocal
```

## Quick start

1. Open QuPath
2. Navigate to **Extensions** -> **Tiles to Pyramid** -> **Tiles-to-pyramid**
3. The **Tiles to Pyramid** dialog opens.
4. Under **Stitching Method**, choose how your tile positions are recorded (see "Stitching methods and input layouts" below).
5. Click **Select Folder** and choose the folder that holds your tiles.
6. In **Sub-folders to stitch**, say which folders you mean: leave it empty for the folder you
   selected, type `*` for every sub-folder inside it (one image each), or type text the folders you
   want share. It starts empty and remembers what you last typed.
7. Click **Stitch**. Pressing Enter in a field does not start it.

When two or more images will be written (or one with something that looks wrong), a **Tiles to Pyramid - Check before stitching** window first lists them, with a note on any that look wrong; **Stitch** goes ahead and **Back to settings** returns with nothing written. Then a **Tiles to Pyramid progress** window opens and follows the stitch (see [The stitch dialog](#the-stitch-dialog-field-by-field)). QuPath stays usable, but a second stitch cannot start
until this one finishes. When it does, a **Tiles to Pyramid - Result** window lists the full path of
each output file (you can copy the paths from it), and an **Open output folder** button to go straight
there. Output is written into the folder you selected.

If no tiles are found, that window says so instead, and names what it did find: how many TIFFs are
in the folder and, when the evidence is there, which method would have read them. **Back to
settings** reopens the dialog with your choices intact. The commonest cause is the Stitching Method
being the one you used last rather than the one this folder needs.

<details>
<summary><b>Stitching methods and input layouts</b> -- how each method reads tile positions, and how to lay the folders out</summary>

## Stitching methods and input layouts

### 1. Filename[x,y] with coordinates in microns
For images with coordinates embedded in filenames:
```
image_tile[1000,2000].tif
image_tile[1500,2000].tif
image_tile[1000,2500].tif
```

**Usage:**
- Select the folder containing sub-folders of tiles, or select a single tile folder and leave the sub-folder text empty
- Coordinates in brackets represent physical positions in microns
- Extension automatically calculates tile positions and overlaps

### 2. TileConfiguration.txt file
For ImageJ/Fiji tile configuration format. The XY positions come from `TileConfiguration.txt`; optionally, z-slice and timepoint indices are derived from directory names if tiles are organized in `z{zz}/` or `t{tt}/z{zz}/` subdirectories.

**Basic 2D layout (flat or projected):**
```
# Define the number of dimensions we are working on
dim = 2

# Define the image coordinates
tile_001.tif; ; (0.0, 0.0)
tile_002.tif; ; (1024.0, 0.0)
tile_003.tif; ; (0.0, 1024.0)
tile_004.tif; ; (1024.0, 1024.0)
```

**5D layout with preserved Z-stack (single timepoint):**
Tiles are organized under `z{zz}/` subdirectories; the TileConfiguration.txt file lives in the root and defines the XY mosaic:
```
root/
+-- TileConfiguration.txt (defines XY positions)
+-- z00/
|   +-- tile_001.tif
|   +-- tile_002.tif
|   +-- tile_003.tif
|   +-- tile_004.tif
+-- z01/
|   +-- tile_001.tif
|   +-- tile_002.tif
|   +-- tile_003.tif
|   +-- tile_004.tif
+-- z02/
    +-- tile_001.tif
    +-- tile_002.tif
    +-- tile_003.tif
    +-- tile_004.tif
```

**5D layout with preserved Z-stack and time series:**
Tiles are organized under `t{tt}/z{zz}/` nested subdirectories; TileConfiguration.txt lives in the root:
```
root/
+-- TileConfiguration.txt (defines XY positions)
+-- t00/
|   +-- z00/
|   |   +-- tile_001.tif, tile_002.tif, ...
|   +-- z01/
|   |   +-- tile_001.tif, tile_002.tif, ...
+-- t01/
    +-- z00/
    |   +-- tile_001.tif, tile_002.tif, ...
    +-- z01/
        +-- tile_001.tif, tile_002.tif, ...
```

**Usage:**
- Each group must contain a `TileConfiguration.txt` file (at the root for z/t layouts, or in each angle subdirectory for flat/projected)
- Coordinates in the config are stage positions in micrometers; each is divided by the pixel size to place the tile in full-resolution pixels. Downsampling is applied by the writer when creating the pyramid, not by the position reader.
- On a scope whose stage runs opposite to its camera, tick **Invert X axis** / **Invert Y axis** (QPSC writes these files in stage micrometers and negates both axes on such a scope). Leave both clear for a file written by Fiji's Grid/Collection stitching, whose coordinates are already in image space -- see [If the mosaic comes out mirrored](#if-the-mosaic-comes-out-mirrored)
- In the dialog, check **Pixel size, microns** before stitching. It is locked by default and filled from MicroManager metadata found in the folder, or from `acquisition.pixel_size_um` in the `acquisition_metadata.json` a QPSC acquisition writes (in the selected folder or its parent); with neither it is empty, never a value left from an earlier stitch, and **Stitch** refuses to run until you tick **Manually edit pixel size** and enter it. QPSC and scripts pass the pixel size explicitly
- Tile filenames in the config must match across all z/t planes (the stitcher recursively finds tiles by name, regardless of z/t nesting)
- Flat / projected layouts (no z/t subdirectories) resolve to z=0, t=0 and produce 2D output, unchanged from prior behavior

**Batch Processing Multiple Subdirectories:**
When the matching string matches multiple subdirectories, each subdirectory is stitched independently:
```
input_folder/bounds/
+-- -5.0/
|   +-- TileConfiguration.txt
|   +-- [tile files]
+-- 0.0/
|   +-- TileConfiguration.txt
|   +-- [tile files]
+-- 5.0/
    +-- TileConfiguration.txt
    +-- [tile files]
```
With matching string "." (every folder name here contains a dot) results in:
- `-5.0.ome.tif`
- `0.0.ome.tif`
- `5.0.ome.tif`

### 3. Vectra tiles with metadata
For Akoya/PerkinElmer Vectra imaging systems:
- Reads positioning information directly from TIFF metadata tags
- Uses `TAG_X_POSITION`, `TAG_Y_POSITION`, and resolution tags
- No additional configuration files required

### 4. MicroManager metadata (MMStack or TIFF series)
For Micro-Manager multi-position acquisitions. Shown in the dropdown as **MicroManager (MMStack, TIFF series or NDTiff)**; scripts and QPSC keep using the identifier `"MicroManager metadata (MMStack or TIFF series)"`. Micro-Manager 2's image stack files, separate image files and NDTiff are supported, and Micro-Manager 1.4's separate image files.

**When to use this strategy:** choose it whenever you acquired a multi-position
(XY-tiled) dataset in MicroManager 2 and let MicroManager write the standard
sidecar metadata. Tile positions come from the recorded **stage coordinates**, so
you do not need a `TileConfiguration.txt` or coordinates encoded in filenames.
Point the dialog at the acquisition's root folder and the strategy auto-detects
which of the two layouts you have:

| You have... | MicroManager "Save" setting that produced it | Files on disk |
|---|---|---|
| **Flat MMStack** | "Image stack file" (multi-page `MULTIPAGE_TIFF`) | one `<prefix>_MMStack_<pos>.ome.tif` + `<prefix>_MMStack_<pos>_metadata.txt` per position, all in one folder |
| **Single-plane TIFF series** | "Separate image files" (`SINGLEPLANE_TIFF_SERIES`) | one subfolder per position (`Pos-...`), each with a single-image `img_...tif` + a `metadata.txt` |
| **NDTiff** | "NDTiff" (Micro-Manager 2; also Pycro-Manager's default) | `<prefix>_NDTiffStack.tif` (continued in `_1`, `_2`, ... past 4 GB) holding every image, and one `NDTiff.index` |
| **Micro-Manager 1.4 single-plane files** | Micro-Manager 1.4's "Separate image files" | one subfolder per position, each with `img_TTTTTTTTT_<channel name>_ZZZ.tif` files + a `metadata.txt` |

They come out of the same MicroManager MDA acquisition; the only difference is the
"Save" setting chosen at acquisition time (and, for the last, the Micro-Manager version). You do not
pick the layout in the dialog -- the strategy detects it. Detail on each:

**Flat MMStack** (one OME-TIFF + sidecar per position, all in one folder):
- Reads tile positions from `*_metadata.txt` JSON sidecar files
- Uses authoritative per-tile stage coordinates (`FrameKey-0-0-0.XPositionUm` / `YPositionUm`)
- Each OME-TIFF carries every position as a separate series; the pages of each file are that position's planes (every channel, z-slice and time point), each placed by the MicroManager tag on the page
- A position larger than 4 GB continues into `<prefix>_MMStack_<pos>_1.ome.tif`; its planes join that position, it is not a tile of its own
- Example filenames: `acq_MMStack_Pos-0_000.ome.tif` and `acq_MMStack_Pos-0_000_metadata.txt`

**Single-plane TIFF series** (`SINGLEPLANE_TIFF_SERIES`; one subfolder per position):
- Each position is its own subfolder (e.g. `Pos-1-000_000/`) containing a single-image TIFF (`img_channelNNN_positionNNN_..._zNNN.tif`) and a `metadata.txt`
- Reads per-tile stage coordinates from the `Metadata-<relative/path/to.tif>` block (the JSON key encodes the file name)
- Each TIFF is a genuine single-image file; its channel, z-slice and time point come from its name, or from its `Metadata-` or `Coords-` block, or from the metadata Micro-Manager 1.4 saved inside it, when the name is not of that form

**NDTiff** (select the folder holding `NDTiff.index`, or its parent when the images sit in a `Full resolution` sub-folder):
- Read from `NDTiff.index`, following the format specification in the [NDTiffStorage README](https://github.com/micro-manager/NDTiffStorage) ("Specification for NDTiff v3.x"); versions 2 and 3 are read
- Each image's `channel`, `z` and `time` axes give its plane (a channel given by name, as format 3.2 allows, is ordered by `Summary.ChNames`); every other axis (`position`, or `row` / `column`) names its position
- A position's stage coordinates are the `XPositionUm` / `YPositionUm` of its first image's metadata, else its `Summary.StagePositions` entry
- **Tiled datasets without stage coordinates** (Micro-Manager Magellan explore acquisitions, and other tiled acquisitions whose positions are `row` / `column` axes): when not every position has stage coordinates, but every position has integer `row` and `column` axes and the summary has `GridPixelOverlapX` / `GridPixelOverlapY`, each tile goes at `x = column * (width - GridPixelOverlapX)`, `y = row * (height - GridPixelOverlapY)` pixels, width and height being the dataset's first image's. That is how Micro-Manager lays such tiles out (`CameraTilingStageTranslator.getDisplayedPixel` in AcqEngJ; `NDTiffStorage.getImageBounds`): columns run along x and rows along y in the image, so **Invert X / Y axis** does not apply and the pixel size does not move the tiles. Negative and missing indices keep their places. If some positions do have stage coordinates, all are placed on the grid and a **WARNING** says so
- A dataset of a single position needs no coordinates. Any other position that can be placed neither way is left out with a **WARNING**
- Pixel size from the first `PixelSizeUm` found in the metadata of each position's first image, in index order (the dialog's auto-fill reads only the dataset's first image), else `Summary.PixelSize_um`; z spacing from `Summary.z-step_um`
- Images must be uncompressed, which is the only compression the format defines
- Not supported: NDTiff 1.x, which kept its index inside the TIFF, or a dataset whose `NDTiff.index` is missing. When a stitch finds no tiles, the result window names such stack files under **Not supported**
- Time points can be averaged and z-slices projected first, as for the other layouts; the copy that is stitched is itself an NDTiff dataset (see [Averaging time points and projecting z-stacks](#averaging-time-points-and-projecting-z-stacks-micromanager))

**Micro-Manager 1.4 single-plane files** (a folder per position, named after the position):
- Files are named `img_<frame, 9 digits>_<channel name>_<slice, 3 digits>.tif` (`TaggedImageStorageDiskDefault.createFileName` in Micro-Manager's `mm1.4` source)
- Each position's `metadata.txt` has one `FrameKey-t-c-z` block per file, naming it in `FileName`; the plane comes from that block (its `ChannelIndex`, `SliceIndex`, `FrameIndex`), else from the file name with the channel looked up in `Summary.ChNames`
- Stage coordinates come from each block's `XPositionUm` / `YPositionUm`. For a file without a block, they come from the metadata Micro-Manager 1.4 saved inside the file (it saves every image through ImageJ with its metadata as the "Info" property, ImageJ's tag 50839; `TaggedImageStorageDiskDefault.saveImagePlus`), else from the position's entry in `Summary.InitialPositionList` (written when the acquisition used a position list; matched by the position folder's name to the entry's `Label`, the XY stage being its one device with two coordinates). The plane comes from the file name, else from that saved metadata. A file none of these places is left out with a **WARNING**
- A `metadata.txt` that stops part way, as an acquisition that did not finish leaves it (Micro-Manager closes its brace at the end), is read up to its last complete entry, with a **WARNING**; the files whose blocks were lost are placed as above

Common to all:
- Where a file's per-tile block is missing or malformed, its position comes from the metadata saved inside the file (Micro-Manager 1.4, see above), else from its folder's `Summary.StagePositions` label (Micro-Manager 2) or `Summary.InitialPositionList` entry (1.4)
- Auto-detects pixel size from the metadata's `PixelSizeUm`
- **Channels, z-slices and time points:** every plane is placed by its own channel, z-slice and time point. A single-channel acquisition stitches into one output named after the folder; a multi-channel acquisition into one output per channel, named from `Summary.ChNames`, which **Merge the N channel stitches** combines in the acquisition's channel order. Each output keeps every z-slice and time point it was given (z spacing from `Summary.z-step_um`), unless the time points or z-slices are combined first (see [Averaging time points and projecting z-stacks](#averaging-time-points-and-projecting-z-stacks-micromanager)). For an MMStack page without the MicroManager tag, the plane comes from the order of the `FrameKey-t-c-z` entries in its sidecar, or, with one page per channel and no z or time, page `i` is channel `i`. When none of these says what a page holds, the position is read from its first page only (always the first channel, slice and time point), and a single-plane file is left out; either is reported as a **WARNING** at the top of the result window and in the `.stitch-info.txt` record.
- **Time series and z-stacks per position:** when the acquisition has more than one frame or z-slice per position (any layout), the dialog offers **Combine the N time points of each position** and **Combine the N z-slices of each position**, each a dropdown of **None**, **Mean**, **Max Intensity** and **Min Intensity** (the choices QP Scope's acquisition dialog offers). See [Averaging time points and projecting z-stacks](#averaging-time-points-and-projecting-z-stacks-micromanager).
- **Registration:** each channel is a candidate to measure on, in every layout: **Reference subdirectory** lists the acquisition's channels by name, and **Auto** picks among them. Every position is measured on the same plane of that channel, the middle z-slice of the first time point, and every channel, z-slice and time point of a position receives that position's correction. See [Which channel to measure on](#which-channel-to-measure-on).
- **Acquisition metadata:** every output, and the merged image, gets a `<image stem>.mm-metadata.json` beside it with what Micro-Manager recorded about the acquisition (pixel size, exposure per channel, bit depth, start time, grid, `comments.txt`, ...). See [Micro-Manager acquisition metadata](#micro-manager-acquisition-metadata).
- **Stage axes:** the sidecars record absolute stage coordinates, and whether a rising stage coordinate moves right and down in the camera image depends on how the stage is wired and the camera mounted. The strategy cannot infer that, so it assumes rising stage equals rising pixel. Where that is wrong, tick **Invert X axis** / **Invert Y axis** -- see [If the mosaic comes out mirrored](#if-the-mosaic-comes-out-mirrored).
- No additional configuration files required

**Usage:**
- Select the acquisition's root folder (the folder containing the sidecars, the folder containing the per-position subfolders, or the NDTiff dataset folder). The strategy scans subfolders, so any of the layouts works.
- On a stage-inverted scope, tick **Invert X axis** and/or **Invert Y axis**. Scripted callers set `MicroManagerMetadataStrategy.flipStitchingX` / `flipStitchingY` instead.

**Pixel Size Auto-fill:**
- When you select an input folder, the pixel-size field is automatically filled from the first metadata file's `PixelSizeUm`. The dialog does not scan the default folder, so opening it without choosing a folder first will not pre-fill a pixel size.
- The field is **locked by default** to prevent accidental edits -- a label shows the source (`(from MicroManager metadata)` / `(no MicroManager metadata - tick 'Manually edit' to set)` / `(manual override)`).
- By default the metadata `PixelSizeUm` is authoritative, so an accidental dialog value cannot silently misalign a stitch when the metadata is correct.
- Tick **"Manually edit pixel size"** to override. When ticked, your value **wins over the metadata** -- this is required for scopes whose metadata pixel size is wrong (e.g. laser-scanning microscopes whose zoom factor is not reflected in MicroManager's pixel-size calibration). Symptom of a wrong metadata pixel size: tiles are placed too far apart and overlap regions appear **duplicated** along every seam.

**"Measure from tiles..." (measure the pixel size from the overlap):**
- Shown only for the **MicroManager metadata** method, since it relies on reading MicroManager's sidecar metadata to identify which tiles are neighbors.
- When the metadata pixel size is untrustworthy, click this button to **measure** the true pixel size directly from the data. It phase-correlates (normalized cross-correlation) the overlapping content of neighboring tiles, divides the recorded stage step (µm) by the measured pixel shift, and reports the median over several tile pairs.
- The measured value is written into the field **as a manual override** (so the stitcher uses it) and the source label shows the confidence. If confidence is low (low-texture or low-overlap tiles), verify the result and adjust manually.

#### If the mosaic comes out mirrored

On a scope where a stage axis runs opposite to the camera, every tile lands in its
mirrored slot. That is easy to miss, because the mosaic is still the right size and
the overlap still measures correctly -- it looks plausible until you read it.

The reliable check is registration. Turn on **Solve tile overlaps** and watch the
log. With the axes right, the seams match decisively:

```
12/12 edges accepted, overlap 10.0% x 10.0%, corrections mean 8.50 px / max 12.45 px
```

With an axis inverted, nothing matches, because the bands being compared are
opposite edges of the two tiles:

```
no edge survived the confidence gates; keeping nominal positions
```

Tick **Invert X axis**, **Invert Y axis**, or both until the seams are accepted.
The setting belongs to the microscope rather than the run, so it is remembered
between stitches, and the `.stitch-info.txt` written beside the output records
which axes were negated. QPSC's own MicroManager stitch dialog carries the same
two checkboxes, seeded from the scope configuration.

The same two boxes appear for **TileConfiguration.txt**, whose coordinates are
stage micrometers when an acquisition wrote the file. Leave them clear for a
`TileConfiguration.txt` written by Fiji's Grid/Collection stitching: those
coordinates are already in image space. They are not offered for Vectra or
Filename[x,y], whose positions are image-space by construction.

### Input directory structure

One run uses one Stitching Method, so every sub-folder it selects must use that method's layout.

```
input_folder/             Method: Filename[x,y]; sub-folder text: slide
+-- slide001_tumor/
|   +-- tile_001[0,0].tif
|   +-- tile_002[1000,0].tif
|   +-- tile_003[0,1000].tif
+-- slide002_normal/
|   +-- tile_001[0,0].tif
|   +-- tile_002[1000,0].tif
+-- slide003_control/
    +-- tile_001[0,0].tif
    +-- tile_002[1000,0].tif
```

</details>

<details>
<summary><b>The stitch dialog, field by field</b> -- every control, what it does, and what it defaults to</summary>

## The stitch dialog, field by field

The dialog does not block QuPath: you can keep working, or look at images, while you fill it in. After **Stitch**, a **Tiles to Pyramid progress** window shows the step (preprocessing, checking the images to write, stitching, merging channels, as the run needs), a progress bar, the image being written ("Image 3 of 12: DAPI", with how many have failed so far), and the time used and left. The bar covers the whole batch, weighted by each image's estimated size. Closing it does not stop the stitch; choosing **Tiles to Pyramid** again while the stitch runs brings it back. A stitch cannot be canceled once started. When it ends, the result window opens; it does not block QuPath either.

**Batches and the check before stitching.** With **Sub-folders to stitch** set to `*` or a name fragment, every matching sub-folder becomes its own image, and every one is stitched with the same settings (method, pixel size, compression, stage axes, registration). Before anything is written, the tiles are found as the stitch will find them and a **Tiles to Pyramid - Check before stitching** window lists one row per image: tiles, tile size, pixel type, planes and image size, with a **Check** note on any image that differs from most of the others (tile size, pixel type, tile count) or whose layout suggests a pixel size that does not belong to its tiles (tiles overlapping by 45% or more, or most neighbors 10% of a tile or more apart). Below the table it lists what the tile search left out: a folder with TIFF files but no `TileConfiguration.txt`, tiles a `TileConfiguration.txt` lists that are missing or unreadable, a folder that could not be read. The window opens for any batch of two or more images, and for a single image only when something is flagged; **Stitch** goes ahead, **Back to settings** returns to the dialog with nothing written. With **Merge the N channel stitches** ticked, the check also compares the area each image covers (its position and size in the stage frame, within 2%): channels of one acquisition cover the same area tile for tile, while separate regions do not, and a merge would overlay them. When they differ, the window says so, names each image whose area differs from the one most of them share, and offers **Stitch without merging** next to **Stitch and merge anyway**. A note is a reason to look, not a refusal: an image differing from the rest can be intended (a batch of unrelated slides is not compared on tile count unless most of them agree).

While writing, one image's failure does not stop the batch: the next image is written, and the result window says which images failed and why (for example `Region_04: OutOfMemoryError: Java heap space`). A tile that cannot be read while writing leaves a blank patch, and the result window names the tile. Every problem found while finding tiles, and each image whose layout looks wrong, is a **WARNING** line in the result window naming its image.

| Parameter | Description | Default |
|-----------|-------------|---------|
| **Stitching Method** | How tile positions are read: "Vectra tiles with metadata", "Filename[x,y] with coordinates in microns", "TileConfiguration.txt file", or "MicroManager (MMStack, TIFF series or NDTiff)". Remembered as soon as it is changed | Last-used (initially TileConfiguration.txt file) |
| **Folder location** (**Select Folder**) | The folder that holds your tiles. Stitched images are written **into this same folder** | Last-used folder (initially your home directory) |
| **Pixel size, microns** | Physical size of each pixel in micrometers. Auto-detected from MMStack `*_metadata.txt` sidecars when available; field is locked by default. Tick "Manually edit pixel size" to override. Hidden for the Vectra method, whose tiles carry pixel positions | Detected from metadata; otherwise the last manually entered value (initially 7.2) |
| **Downsample** | Downsampling factor for output | Last-used (initially 1) |
| **Compression type** | How pixels are compressed. Lossless: `LZW` (widely readable), `ZLIB` (smaller, slower), `J2K` (smallest lossless, slow, handles 16-bit), `UNCOMPRESSED`, `DEFAULT` (the writer chooses: Bio-Formats picks the OME-TIFF codec, OME-Zarr uses zstd). Lossy: `J2K_LOSSY`, and `JPEG` which is 8-bit RGB only. For OME-Zarr these map to Blosc codecs: `LZW`/`ZLIB` to zlib, `UNCOMPRESSED` to none, everything else to zstd -- so choosing a lossy codec with OME-Zarr silently gives you a lossless one, and the log says so | Last-used (initially J2K) |
| **Output format** | **OME-TIFF (single file)**: one pyramidal `.ome.tif` with OME-XML metadata, widely readable. **OME-Zarr (NGFF 0.4, Zarr v2)**: an `.ome.zarr` directory of chunks, written in parallel, suited to cloud storage; the versions written are what QuPath's bundled reader opens, so check what your other tools accept | Last-used (initially OME-TIFF) |
| **Sub-folders to stitch (\* = all)** | Which folders are stitched, and how many images come out. **Empty** stitches the selected folder itself, and only that folder -- one image. **`*`** stitches every sub-folder, one image each. **Any other text** stitches the sub-folders whose name contains it, one image each; matching is case-sensitive. Not used by the MicroManager method, which finds its own positions | Last-used (initially empty) |
| **Stage axes: Invert X axis / Invert Y axis** | Shown for the two methods whose tile positions are stage coordinates -- MicroManager and TileConfiguration.txt. Negates stage X and/or Y before converting to pixels, for a scope whose stage runs opposite to its camera on that axis. Leave both clear for a Fiji-written TileConfiguration.txt, which is already in image space. See [If the mosaic comes out mirrored](#if-the-mosaic-comes-out-mirrored). Remembered, since it describes the microscope | Off, off |
| **Combine the N time points of each position** | Shown only for the MicroManager method when the acquisition has more than one frame per position. **Mean**, **Max Intensity** or **Min Intensity** reduces each position's frames, per pixel, into a copy beside the folder and stitches that; **None** keeps every time point. See [Averaging time points and projecting z-stacks](#averaging-time-points-and-projecting-z-stacks-micromanager). Choice is remembered | Mean |
| **Correct uneven brightness with a flat-field profile** | Shown only for the MicroManager method. For a detector with no background image, such as a PMT. Choose a profile folder fitted with **QP Scope > Utilities > Image Quality > Estimate Flat-Field from Tiles (BaSiC)...**, or with `python -m microscope_imageprocessing.correction.flatfield`. Each plane is corrected after the time points are combined and before any z projection, as `(raw - offset) / flatfield + offset`, so the background keeps its value. The copy that is stitched gets `_ff` in its name, and the stitch record names the profile. A profile fits one detector, objective, zoom and channel; other channels are left alone, and a profile of a different size is refused. It evens out brightness but does not improve signal to noise. |
| **Combine the N z-slices of each position** | Shown only for the MicroManager method when the acquisition has more than one z-slice per position. **Max Intensity** takes the per-pixel maximum over each channel's slices (the usual choice for fluorescence and SHG), **Min Intensity** the minimum, **Mean** the average, after the time points are combined, into the same copy; **None** keeps every slice. Choice is remembered | Max Intensity |
| **Merge the N channel stitches into one multichannel image** | Shown only when 2+ matching sub-folders of single-channel (non-RGB) tiles will be stitched, or when a MicroManager acquisition has multiple channels. Combines the per-channel stitches into one multichannel `<folder>_merged` image; the per-channel images are kept. When the stitch produces fewer images than N, the result window says so. See [Merging channels in the dialog](#merging-channels-in-the-dialog). Choice is remembered | On |
| **Z spacing (um), N z-slices** | Shown only for the TileConfiguration.txt method when the tile folders hold `z{nn}/` folders (2 or more). The distance between z-slices written to the output. Filled from the `acquisition_metadata.json` a QP Scope acquisition writes beside its tile folders (`acquisition.z_stack.z_step_um`), looked for in the selected folder and then its parent. Left empty, the spacing is unknown: the stitch still takes it from that file if it finds one, and otherwise the output records no z spacing. MicroManager input takes `Summary.z-step_um` instead, with no field. See [Z-stacks and time series](#z-stacks-and-time-series) | From `acquisition_metadata.json`; empty without one |
| **Solve tile overlaps (content-based registration)** | Checkbox to enable overlap measurement and correction. When enabled, measures the real overlap between neighboring tiles and corrects their positions before stitching, closing seams caused by stage backlash and drift. Writes a `TileRegistration.txt` solution file beside the tiles. Choice is remembered between sessions. See [Tile registration](#tile-registration) for details. | Off (faster, nominal positions) |
| **Reference subdirectory** | Shown when overlap solving is on: what the overlaps are measured on. **Auto (best match)**, a named sub-folder (for MicroManager, a channel), or **Normalized merge of all** when there are two or more. Every sub-folder is then placed with that one result. See [Tile registration](#tile-registration) | Auto |

### Result window and warnings

When a stitch completes, the **Tiles to Pyramid - Result** window appears listing:
- The full path of each output file (which you can copy)
- An **Open output folder** button to navigate there
- What registration did, when it was asked for -- how many seams were accepted, which channel
  they were measured on, and how many tile placements moved
- The images that failed, each with its reason, when any did (for example `Region_04: OutOfMemoryError: Java heap space`)
- A line beginning **WARNING:** for each image whose geometry looks implausible, named after its image (for example `Region_04: The tiles overlap by X% x Y%, ...`), and for each problem the tile search left out or could not read. There is no matching "OK"
  line; a stitch with nothing to report simply does not have one

If a warning reads **WARNING: DAPI: The tiles overlap by X% x Y%**, this means that image's overlap is far larger than any real acquisition would arrange (real acquisitions use 5–20% overlap). The most likely cause is a pixel size that does not match your tiles — too large a value packs the tiles together. Check your pixel-size setting and re-stitch with the correct value. The image was still written, so check it before using it.

### Output format options

#### OME-TIFF (Traditional)
- **Structure**: Single pyramidal TIFF file
- **Compatibility**: Widely supported by QuPath, ImageJ, and most imaging software
- **Use Case**: General purpose, local storage, maximum compatibility
- **Extension**: `.ome.tif`
- **Compression**: chosen from QuPath's OME writer types -- `LZW`, `JPEG`, `J2K`, `J2K_LOSSY`, `ZLIB`, `UNCOMPRESSED`, `DEFAULT`
- **Best For**: Desktop workflows, maximum software compatibility

#### OME-ZARR (Cloud-Native)
- **Structure**: Directory containing chunked arrays
- **Compatibility**: QuPath 0.7.0+, napari, Python imaging libraries
- **Use Case**: Cloud storage, large datasets, parallel processing
- **Extension**: `.ome.zarr` (directory)
- **Metadata**: NGFF 0.4 `multiscales` and `omero` in `.zattrs`, plus `OME/METADATA.ome.xml` as
  QuPath's own OME-Zarr writer writes it. QuPath reads the pixel size, z spacing and time
  increment from that XML file only (Bio-Formats' Zarr reader keeps the `multiscales` scale as
  text); stitches from 0.9.1
  and earlier have no XML file and open in QuPath without a pixel size
- **Compression**: the same OME writer type you pick is mapped to a Blosc codec internally (e.g. `LZW`/`ZLIB` -> zlib; `J2K`/`JPEG` -> zstd, since JPEG has no Blosc equivalent; otherwise zstd). You do not choose the Blosc codec directly
- **Best For**: Cloud storage, collaborative access, very large images (> 10GB)

**Key Advantages of ZARR:**
1. **Direct chunk writing**: writes each chunk as it is composited, without going through Bio-Formats' single-threaded TIFF writer (note: chunk compositing and writing are currently serial, not multi-threaded)
2. **Compression**: Blosc codecs (zstd by default) are often smaller than TIFF LZW for scientific data
3. **Cloud-Optimized**: Native support for S3, Azure Blob, Google Cloud Storage
4. **Partial Access**: Read specific regions without downloading the entire dataset
5. **Parallel Reads**: Multiple processes can read different regions simultaneously
6. **Progress Tracking**: Per-chunk progress callbacks for better user feedback

**About ZARR compression:** you do not select a Blosc codec directly. The OME compression type you
choose in the dialog is mapped to one when writing OME-ZARR: `LZW`/`ZLIB` -> zlib;
`UNCOMPRESSED` -> none; `JPEG`/`J2K`/`J2K_LOSSY` are not available for ZARR and are substituted with
zstd (logged as a warning); anything else -> zstd, a good speed/ratio default. Note this means an
OME-ZARR is always lossless even if you pick `J2K_LOSSY`; that lossy option only takes effect for
OME-TIFF output.

**When to Use ZARR:**
- Stitched images > 5GB in size
- Cloud storage or collaborative workflows
- High-throughput batch processing
- Need for parallel data access
- Long-term archival with cloud backup

**When to Use OME-TIFF:**
- Need maximum software compatibility
- Working with legacy analysis pipelines
- Smaller images (< 2GB)
- Desktop-only workflows
- Sharing with users without ZARR support

</details>

<details>
<summary><b>Tile registration</b> -- close seams by measuring the real overlap instead of trusting the stage</summary>

## Tile registration

Stage coordinates are *nominal*. Real stages have backlash, finite encoder resolution, and thermal
drift across a long acquisition, so tiles placed purely from reported coordinates can leave visible
seams or soft double images inside the overlap band. Registration measures where neighboring tiles
actually line up and corrects the positions before compositing.

Registration is **off by default**. Enable it by setting a mode on the config:

```java
StitchingConfig config = new StitchingConfig(...);

// Measure this folder and write the result for siblings to reuse.
config.setRegistrationMode(RegistrationMode.solve(Path.of(folder, "TileRegistration.txt")));

// Or reuse a previous solve.
config.setRegistrationMode(RegistrationMode.apply(Path.of(folder, "TileRegistration.txt")));
```

### Controls: what you set, and where

Registration is split between two genuinely per-run choices in the stitch dialog and a set of
persistent tuning knobs in QuPath's Preferences.

**In the stitch dialog** (shown when "Solve tile overlaps" is ticked):

- **Overlap %** -- derive it from the tile grid (default) or set X/Y by hand for an acquisition
  whose overlap you know.
- **Reference subdirectory** -- what to measure the overlaps on. The solution is reused by every
  subdirectory. Choices:
  - **Auto (best match)** (default). Measures the same seams on every folder and solves on the one
    where the tiles fit together only one way. A folder of small repeated features can line up in
    several places that all look about equally good; one with large distinct structure usually cannot,
    and it is the safer thing to measure. Weak seams are then re-measured on the other subdirectories,
    and the best match wins. Only the weak seams pay for this extra measurement.
  - **Normalized merge of all** (shown when there are two or more sub-folders). Scales each subdirectory
    by one factor for the whole dataset, then averages them. A dim channel counts as much as a bright
    one, and a feature looks the same in both tiles of a seam. Every seam reads every subdirectory,
    so it takes about N times as long to measure as a single one.
  - **A named subdirectory.** Solve on that one only. No other subdirectory is consulted.

**In QuPath Preferences -> "Tiles-to-pyramid" category** (persistent, shared with QPSC):

| Preference | Default | Meaning |
|---|---|---|
| Minimum match confidence | 0.30 | NCC below which a tile-pair match is not trusted |
| Max shift per step, as % of tile | 2.0 | largest per-neighbor correction searched for |
| Max shift per step, floor (px) | 24 | floor on the above so small tiles keep a usable window |
| Fill unregisterable tiles from neighbors | on | inherit neighbors' correction instead of nominal; also moves a block of tiles that registered only to each other, as one body, to meet its neighbors |
| Nominal pull (lambda) | 0.01 | gauge pin that holds each mosaic piece near nominal stage position; does not shrink real corrections |
| Outlier rejection passes | 2 | iterative passes that down-weight edges disagreeing with global solution (never cut) |
| Low-texture gate | 0.02 | robust coefficient of variation below which a band is featureless |
| Ambiguity ratio | 0.92 | reject when a rival peak scores this fraction of the best |
| Coarsest search downsample | 8 | starting scale of the coarse-to-fine search (power of two) |
| Candidate peaks kept | 3 | peaks carried between pyramid levels |
| Worker threads | 0 (auto) | 0 = half the cores |
| Overlap blending | Last tile wins | how pixels covered by two tiles are resolved (see below) |

Because the tuning lives in global QuPath preferences, QPSC reads the same values -- set them once
and they apply to both a standalone stitch and a QPSC acquisition. The settings actually used are
also written into the `TileRegistration.txt` header, so a solve is self-documenting.

### Overlap blending: the seam, not the position

Registration decides *where* each tile goes. Blending decides what happens to the pixels where two
tiles land on top of each other -- a separate question, and it applies whether or not you register.

| Mode | What it does | Character |
|---|---|---|
| **Last tile wins** (default) | hard cut at the tile boundary | sharp everywhere; shows a visible step wherever two tiles differ in brightness |
| **Linear feather** | weight rises linearly from each tile's edge across the overlap | the common default elsewhere (Fiji Grid/Collection, ASHLAR); hides an intensity step, blurs a little along every join |
| **Cosine feather** | raised-cosine roll-off over the same span | no kink where the ramp ends, so no faint line of its own on smooth backgrounds; blurs slightly more |

**Channel-declared resample policies override your choice.** If a tile declares its channel semantics (`qpsc.resample` in OME metadata), and that policy forbids combining values (`nearest` for label maps, `angular180`/`angular360` for angles), the stitcher automatically switches to **Last tile wins** regardless of your preference. This prevents silent data corruption: a label class the pixel never had, or an angle averaged across its wrap. The log reports when an override occurs. Tiles that declare nothing, or declare `linear`, are stitched with your chosen blending mode.

**The background colour follows the tiles too.** Where no tile reaches, the mosaic is filled white for RGB (brightfield, where empty glass is white) and black for everything else. An RGB tile that is not brightfield can declare `qpsc.background` = `black` in its OME metadata, as LC-PolScope orientation colour tiles do, and the empty area is then black.

**Reach for a feather to fix an *intensity* seam, not a positional one.** Uneven illumination, or
exposure that drifted across a long acquisition, leaves neighboring tiles at different brightness,
and no amount of correct positioning removes the line between them -- that is what feathering is
for. It cannot fix a misplaced tile, and it makes one look worse: feathering averages two views of
the same feature, so wherever the tiles disagree the average is a soft double image. Register first,
then decide whether a seam remains that is worth trading sharpness for.

The overlap the feather spans is measured from where the tiles actually ended up, so it accounts for
any registration corrections rather than assuming the overlap percentage used at acquisition. The
default costs nothing: it takes the same direct raster-copy path it always did and produces
byte-identical output.

### Why solve once and reuse

Polarization angles and fluorescence channels are captured at the **same stage position** for a
given tile. If each were registered independently, each would get its own corrections and the
angles would end up misregistered against *each other* -- the channels of one field would no longer
overlay, which is worse than leaving everything on a shared nominal grid.

So exactly one subdirectory is solved (the slow part) and every sibling reuses it (effectively
free). In an acquisition that means: stitch the reference angle first in `Solve` mode, then the
remaining angles, `.biref`/`.sum` outputs, or channels in `Apply` mode. A caller that stitches
each subdirectory separately but wants the solve to see all of them (for a normalized merge, or the
automatic choice) calls `StitchingWorkflow.solveRegistration(config, subdirs)` first, then stitches
every subdirectory in `Apply` mode.

### Which channel to measure on

Mixing channels is safe because every channel of a tile was captured at the same stage position:
the tile-to-tile offset is the same in all of them, and a constant chromatic shift between channels
is shared by both tiles of a seam, so it cancels.

- **Auto** ranks candidates by how decisively the correlation peak beats its nearest rival on a
  sample of seams. It no longer uses a texture score (spread over median of the tile center). That
  score answered a different question and ranked a clean nuclear stain *last*, because a dark,
  uniform background makes the ratio small even though it registers well.
- **Normalized merge**: each channel's scale is `1 / (white - black)`, where black and white are
  the 1st and 99.9th percentiles of up to 64 center crops (512 px square, every 4th pixel) sampled
  evenly across the grid. The cost is the same for 40 tiles or 40,000. The black point is not
  subtracted, because correlation ignores a constant offset. The high white percentile keeps a
  sparse stain from being mistaken for background. The scales are written into
  `TileRegistration.txt`.
- **Channels stored in one file** (multi-band tiles) are still averaged band by band with equal,
  unscaled weights. Normalization applies only across subdirectories.
- **Z-slices and time points:** every position is measured on one plane, the same for every channel
  and position: the middle z-slice of the first time point in the stitch (for 4 slices, the second;
  a position without that plane uses its nearest slice of its earliest time point). The middle of
  a stack set around focus is usually its sharpest slice, and the first time point is the one every
  position has, even when an acquisition was stopped early. This holds for a MicroManager
  OME-TIFF per position (the plane's page), a single-plane series (the plane's file) and
  `t{nn}/z{nn}/` channel folders alike. The solution file's header says which plane was measured
  (`measured plane: z-slice 2 (middle of 5) of time point 0 (first of 3)`).
- **MicroManager channels** are candidates like sub-folders: **Reference subdirectory** lists them
  by the names their stitches take, Auto compares them, and a channel whose first plane is empty no
  longer stops the solve. (Up to 0.8.2 an OME-TIFF per position was always measured on its first
  page, the first channel's first slice.)

The solution file is also durable -- a re-stitch can reuse a solve rather than repeat it, and it
can be read when a mosaic looks wrong. It records the pixel size, downsample, flip flags and tile
size it was solved for, and refuses to be applied to a run that does not match.

### Log output and tuning feedback

During a registration run, the extension logs diagnostic information to help you calibrate the "Max shift per step" preference:

```
Per-edge shifts used: max X 12 px (1.17% of tile), max Y 8 px (0.78%); search allowed 20 px (1.95%) x 20 px (1.95%)
```

This tells you:
- The **largest correction** any edge actually needed (12 px in X, 8 px in Y)
- What **percentage of the tile** that represents (1.17% and 0.78%)
- The **search window** your "Max shift per step" preference allowed (20 px, 1.95%)

If the maximum shift approaches or exceeds 80% of the allowance, you'll see a warning:

```
Per-edge shifts reached 90% of the search allowance -- real corrections may be clipped. Raise 'Max shift per step' in the Tiles-to-pyramid preferences and re-run.
```

**How to use this feedback:** A shift well under the allowance (e.g., 12 px used out of 20 px allowed, or 60% of the window) means your setting is comfortable and could even be tightened. A shift approaching or exceeding 80% of the allowance means the search window may be clipping real corrections, and you should raise "Max shift per step" and re-run. Since the same percentage means different physical distances on different objectives (2% of a 40x tile ≠ 2% of a 10x tile), this per-run feedback lets you tune from evidence rather than guessing.

### Requirements and limits

- **Tiles must overlap.** At 0% overlap adjacent tiles share no content, so there is nothing to
  correlate: registration reports the grid as degenerate, warns, and changes nothing. ~10% is a
  reasonable starting point. (A 0%-overlap grid is also the most common cause of visible seams in
  the first place.)
- **Per-neighbor shifts are bounded to a plausible stage step**, so a low-texture band cannot lock
  onto a far-away wrong peak. Each per-edge correction is checked before solving to ensure it does
  not exceed the overlap band (indicating a false match rather than a real measurement). The
  *cumulative* correction across a large grid can be tens or hundreds of pixels -- that is the
  running sum of many small per-step errors, and is legitimate -- and is preserved intact. A
  systematic scale error of a fraction of a percent reaches hundreds of pixels across a long
  acquisition, which is why the per-edge bound (limiting individual overlap measurements) is
  distinct from the per-tile correction (which accumulates freely).
- **Unmeasurable tiles inherit their neighbors, not nominal.** A near-blank tile whose overlap has
  no texture to correlate is filled from the smooth correction field its registered neighbors
  define, rather than being pinned to its raw stage position. Pinning such a tile to nominal inside
  a grid that everything else shifted by tens of pixels is what used to produce a doubled edge with
  a bright gap.
- **So does a block that registered only to itself.** When every seam between one group of tiles
  and the rest is rejected (a narrow neck of a region whose three seams were low-texture or
  ambiguous, say), the group is a separate piece of the accepted-edge graph. The solve places each
  piece at its own stage mean, so the group's tiles are right relative to each other but the group
  as a whole sits where the stage said while the rest of the mosaic has moved: a white gap and a
  sideways step across the whole neck, with real overlap on both sides (PPM, 2026-10-26). The group
  is now shifted as one body to meet its neighbors, and the log says so (`Attached N block(s)`).
  Only a group with no grid path at all to the main piece still falls back to nominal, and the log
  reports those too. Every rejected seam is now listed by tile name with the numbers the gate saw.
- **Translation only.** Rotation and scale are not corrected. A systematic scale error (e.g. a
  slightly wrong pixel size) is absorbed as a smooth field of per-tile translations -- it stitches
  correctly, but the corrections grow toward the edges of the grid; fixing the pixel-size
  calibration at the source shrinks them.
- **The grid itself may be rotated, and the overlap band follows it.** Corrections are translations,
  but the *nominal lattice* is often not axis-aligned: a fraction of a degree between stage and
  camera, or an alignment refinement that solved a small rotation, makes consecutive columns drift
  in Y and rows drift in X. Each edge's band is therefore read at the offset given by **both** axes.
  Reading it on the seam axis alone makes the two bands cover different regions of the slide, so the
  drift is measured as an offset and then applied on top of the nominal that already contained it --
  see the falsified guarantee below.
- **A correct nominal position beats a confident wrong correction.** Featureless bands, blown-out
  fields, lone dust specks, and repeating texture are all detected and refused rather than guessed
  at, so a *rejected* match degrades to nominal.

  This is a statement about the gates, and it was over-claimed until 2026-08-20: the gates cannot
  catch a match that is confident and correct *for the region it was given* when the wrong region
  was handed to it. Reading each edge's band on the seam axis only did exactly that on a rotated
  grid -- NCC 0.95-0.99, every edge accepted, empty reject histogram, and a spurious shift equal to
  the perpendicular drift applied to every seam, which is **worse than nominal**, not "no
  improvement". Fixed in the same release; `rotatedGrid_isNotMoved` now holds the line. The general
  lesson stands: when registration looks wrong, check what the band was pointed at before you
  suspect the solver.
- `TileConfiguration.txt` is never modified; corrections are applied in memory, so re-running is
  safe.

</details>

<details>
<summary><b>Channels and merging</b> -- what happens to color and to per-channel folders</summary>

## Channels and merging

A tile's channel layout is detected from the **first tile's** pixel format and carried through on
every `(z, t)` plane:

| Input tile | Support | Result |
|---|---|---|
| **RGB brightfield** -- one 3-band 8-bit file per tile (e.g. H&E) | Full | stitched as RGB (any tile with >=3 bands at 8-bit is treated as RGB) |
| **Single channel** -- one 1-band file per tile (8- or 16-bit) | Full | stitched as grayscale |
| **Multichannel in one file** -- one file per tile with >3 bands, or >=3 bands at 16-bit | Not preserved in a single stitch | the compositor builds only a grayscale or RGB plane, so the extra channels are dropped. Split the channels into separate stitches instead (below) |
| **Highly multiplexed** (e.g. 8-40 channel fluorescence) | Via per-channel stitching + merge | see below |

**The multichannel / multiplex pattern.** Fluorescence and multiplex data are stitched **one channel
at a time**: each channel is its own input subdirectory, producing one single-channel pyramid per
channel. Those per-channel pyramids are then combined into a single multichannel OME-TIFF or OME-ZARR
by a separate **channel-merge** step (`ChannelMerger`), which requires them to share the same width,
height, and pixel type. In the stitch dialog it appears as a "Merge the N channel stitches..." checkbox
when the selected folder holds two or more matching sub-folders of single-channel tiles (or when a
MicroManager acquisition has multiple channels); it stays hidden for RGB tiles or a single tile folder.
For MicroManager, each channel's planes are stitched to an image of their own, with its z-slices and
time points, and the merge combines those. The merged image is written as `<folder>_merged` beside the tiles; the per-channel images
that feed it are moved into `<folder>_channels/` (best-effort: a file that cannot be moved stays put),
with channels named after the sub-folders (or after the channel names from `Summary.ChNames` for
MicroManager). QPSC and scripts call `ChannelMerger` directly. Co-registration across the
channels is why registration is solved once and reused by every channel (see
[Tile registration](#tile-registration)).

### Merging channels in the dialog

```
IF_run/                  Stitching Method: TileConfiguration.txt file; sub-folder text: 20x
+-- DAPI_20x/            TileConfiguration.txt + single-channel 16-bit tiles
+-- FITC_20x/            TileConfiguration.txt + tiles with the same file names as DAPI_20x
+-- TRITC_20x/           TileConfiguration.txt + tiles with the same file names
```

Select `IF_run`, tick **Merge the 3 channel stitches into one multichannel image**, and click
**Stitch**. The merged image `IF_run_merged.ome.tif` is written into `IF_run/` with channels
`DAPI_20x`, `FITC_20x`, `TRITC_20x`, and the per-channel images `DAPI_20x.ome.tif`, `FITC_20x.ome.tif`,
`TRITC_20x.ome.tif` are moved into `IF_run_channels/`.

What to know before relying on the merged image:

- **When the option appears.** Only when the folder and sub-folder text select two or more
  sub-folders, and the first `.tif`/`.tiff` of the first sub-folder (by name) is not RGB. That tile
  is looked for at the top of the sub-folder first, then up to two folder levels down, so channel
  folders that keep their planes in `t{nn}/z{nn}/` count. "N" is the number of matching
  sub-folders; only that one tile is checked, so keep every matching sub-folder single-channel,
  with the same tile size and pixel type. For MicroManager, "N" is `Summary.Channels`.
- **"RGB" means 3 or more bands at 8-bit** (or a packed RGB image type). 8-bit multichannel
  fluorescence tiles therefore count as RGB and hide the option; save one channel per file to use it.
- **Channel order and names.** MicroManager channels keep the acquisition's order
  (`Summary.ChNames`): channels acquired as TRITC, DAPI, FITC merge as TRITC, DAPI, FITC. Channel
  folders record no acquisition order, so their channels are ordered by the per-channel output file
  name (plain text order, case-sensitive, so `ch10` sorts before `ch2`; zero-pad numbers). Either
  way each channel is named after its output's file stem. Writer suffixes (`_<n>x_downsample` for downsampling, and `_<n>` for uniqueness when a file
  is re-run into a folder that already holds the outputs) are automatically stripped from the merged
  channel names.
- **Channel colors are assigned automatically.** Named channels (`DAPI`, `HOECHST`, `FITC`, `GFP`,
  `TRITC`, `CY3`, `RFP`, `TEXAS RED`, `CY5`, `647`) are assigned their conventional display colors.
  A bare number in the range 340–800 nm is read as an excitation wavelength and colored according to
  the convention for that filter cube (385 nm blue, 475 nm green, 550 nm red, 621 nm magenta).
  Unrecognized names fall back to QuPath's own palette by position, which at least makes channels
  tellable apart. A source channel that supplied a real color keeps it. Colors can be overridden in
  QuPath afterwards, or by calling `ChannelMerger.merge(..., channelColors, ...)` from a script.
- **Width, height and pixel type must match.** If they differ, no merged image is written; the
  per-channel images remain in the folder.
- **Partial failures.** If one sub-folder fails to stitch, the rest are still merged, so the merged
  image lacks that channel. Check the "Failed:" list in the result window before using it. When
  the stitch produced fewer images than the N channels offered, the result window says how many,
  and with fewer than two nothing is merged. Per-channel
  images that were successfully stitched before the failure are still moved to `<folder>_channels/`.
  The exception is a stitched channel image that is there when the merge starts but is then missing
  or cannot be opened (for example, a file locked by a virus scanner, or a truncated write). The merge
  then stops, names the file in the error, and writes nothing, so no image is labeled with the wrong
  channel names.
- **With Solve tile overlaps.** All channels share one registration solve, applied by tile file
  name. Tiles must have the same file names in every channel folder; otherwise the non-reference
  channels stay at their nominal positions and will not line up in the merged image.

</details>

<details>
<summary><b>Output files and the stitch record</b> -- what is written, where, and how to see how an image was produced</summary>

## Output files and the stitch record

Output is written into the folder you selected, one file per stitched folder, named after it:
- When the sub-folder text is empty: the selected folder is stitched on its own and the output is named after it
- When processing multiple sub-folders: each gets its own output file named after the sub-folder

```
input_folder/             (the folder you selected)
+-- slide001_tumor/
+-- slide002_normal/
+-- slide003_control/
+-- slide001_tumor.ome.tif
+-- slide002_normal.ome.tif
+-- slide003_control.ome.tif
```

A single tile folder, sub-folder text left empty:
```
scan_042/                 (select scan_042 itself)
+-- tile[0,0].tif
+-- tile[1000,0].tif
+-- scan_042.ome.tif      (output)
```

When processing angle sub-folders with sub-folder text ".":
```
bounds/                   (the folder you selected)
+-- -5.0.ome.tif
+-- 0.0.ome.tif
+-- 5.0.ome.tif
```

### Stitch record

Every stitched image gets a plain-text `<image stem>.stitch-info.txt` beside it. It records the source tiles, the stitch settings (method, pixel size, downsample, stage-axis negation, blending, format, compression), what registration did, including the solution file's header, and the software versions. A merged multichannel image's record lists its per-channel inputs and includes each one's record. The file is ASCII `[section]` headings followed by `key: value` lines, so a host application such as QPSC can append its own sections. For MicroManager input an `[acquisition metadata]` section names the image's `.mm-metadata.json`.

### Micro-Manager acquisition metadata

A MicroManager stitch writes `<image stem>.mm-metadata.json` beside every image it writes: each
per-channel stitch and the merged image (after a merge the per-channel files move into
`<folder>_channels` with their images). It holds what Micro-Manager recorded that the image file
cannot carry, as pretty-printed UTF-8 JSON in this key order; a key is left out when the metadata
has no value for it.

| Key | From |
|---|---|
| `source_folder`, `source_folder_name` | the acquisition folder (for a preprocessed copy, the folder it was made from) |
| `preprocessed_copy` | only when a preprocessed copy was stitched: that copy's folder |
| `stitched_output` | the image's file name |
| `pixel_size_um`, `pixel_size_affine`, `z_position_um`, `bit_depth` | the first channel's plane at the first time point and slice (`PixelSizeUm`, `PixelSizeAffine`, `ZPositionUm`, `BitDepth`) |
| `z_step_um`, `pixel_type`, `tile_width`, `tile_height`, `start_time`, `micro_manager_version` | `Summary` (`z-step_um`, `PixelType`, `Width`, `Height`, `StartTime`, `MicroManagerVersion`) |
| `exposure_ms` | `Exposure-ms` of each channel's first plane: a number for an image of one channel, an object keyed by channel name for a merged image |
| `channels` | the image's channels, from `Summary.ChNames` |
| `tile_count`, `grid_rows`, `grid_cols` | `Summary.StagePositions`: entries, and the largest `GridRow` / `GridCol` plus one |
| `comments_txt` | the acquisition folder's `comments.txt` |

Everything is read from the sidecar of the acquisition's first position (`Summary.StagePositions[0]`,
or the first sidecar by path when that cannot be found), so it does not depend on the order a
folder is listed in. For NDTiff, the dataset's summary metadata stands in for the sidecar's
`Summary`, and the metadata of the first position's earliest image of each channel for its planes. The operator's user name and computer name, which `Summary` also holds, are
not written. This replaces the file QPSC's "Stitch MicroManager Folder" wrote before it was
removed.

</details>

<details>
<summary><b>Examples and special cases</b> -- scripted stitching, batch runs, rotation angles</summary>

## Examples and special cases

### Example workflows

#### Basic Stitching (OME-TIFF)
```java
// Programmatic usage example - traditional OME-TIFF output
StitchingConfig config = new StitchingConfig(
    "Filename[x,y] with coordinates in microns",  // Strategy
    "/path/to/input/folder",                      // Input path
    "/path/to/output/folder",                     // Output path
    "LZW",                                        // Compression
    0.5,                                          // Pixel size (um)
    1.0,                                          // Base downsample
    "slide",                                      // Matching string
    1.0,                                          // Z-spacing (um)
    StitchingConfig.OutputFormat.OME_TIFF         // Output format
);
String result = StitchingWorkflow.run(config);
```

#### Cloud-Native ZARR Output
```java
// High-performance ZARR output with fast compression
StitchingConfig config = new StitchingConfig(
    "Coordinates in TileConfiguration.txt file",
    "/data/microscopy/slides",
    "/data/output/stitched",
    "zstd",                                       // ZARR compression (fast + good ratio)
    0.25,                                         // 0.25 um/pixel
    1.0,                                          // Base downsample
    ".",                                          // Sub-folders whose names contain "." (e.g. 0.0, 5.0)
    1.0,                                          // Z-spacing
    StitchingConfig.OutputFormat.OME_ZARR         // ZARR format
);
String result = StitchingWorkflow.run(config);
// Output: one <subdir>.ome.zarr directory per sub-folder whose name contains "."
```

#### Batch Processing with Downsampling (TIFF)
```java
StitchingConfig config = new StitchingConfig(
    "Coordinates in TileConfiguration.txt file",
    "/data/microscopy/slides",
    "/data/output/stitched",
    "JPEG",                                       // TIFF compression
    0.25,                                         // 0.25 um/pixel
    4.0,                                          // 4x downsample
    "H&E",                                        // Process only H&E slides
    1.0,
    StitchingConfig.OutputFormat.OME_TIFF         // Traditional TIFF
);
String result = StitchingWorkflow.run(config);
```

### Special use cases

#### Rotation Angle Processing
For workflows with multiple rotation angles stored in separate folders:
```
bounds/
+-- -5.0/
|   +-- TileConfiguration.txt
|   +-- [9 tiles]
+-- 0.0/
|   +-- TileConfiguration.txt
|   +-- [9 tiles]
+-- 5.0/
    +-- TileConfiguration.txt
    +-- [9 tiles]
```
Using matching string "." will create three separate stitched images, one for each angle.

</details>

<details>
<summary><b>Z-stacks and time series</b> -- preserved from separate files per plane (TileConfiguration.txt) and from MicroManager acquisitions</summary>

## Z-stacks and time series

Z-slices and timepoints are preserved in two cases: each plane a separate tile file, placed in
`z{nn}/` (and optionally `t{nn}/`) subdirectories and stitched with the **TileConfiguration.txt**
strategy; or a **MicroManager** acquisition in any of its layouts, whose planes are placed by the
channel, z-slice and time point MicroManager recorded for each one. Either way the output is a
genuine multi-plane pyramid: each `(z, t)` plane is composited from only the tiles at that plane,
and both output formats declare the Z/T sizes. The z spacing written is, in this order: the value
the caller gave (the dialog's **Z spacing** field for TileConfiguration.txt input, the
`zSpacingMicrons` of a `StitchingConfig`, which QPSC fills from its z-stack step); else what the
acquisition recorded (`acquisition.z_stack.z_step_um` in a QPSC `acquisition_metadata.json` beside
the tile folders, or `Summary.z-step_um` for MicroManager input); else none: an OME-TIFF then has no
`PhysicalSizeZ`. A value of 0 or less means "unknown". The `.stitch-info.txt` record gives the
spacing and, when it was read from the acquisition, where from. (Until 0.9.1, TileConfiguration.txt
input was always written with 1 um.) In OME-Zarr output a known spacing is the z scale in
micrometers and `PhysicalSizeZ` in `OME/METADATA.ome.xml`; an unknown one is a z scale of 1 with no
unit on the z axis and no `PhysicalSizeZ`, and the record says so. NGFF 0.4 requires a scale for
every axis and gives 1 as the value when no physical scale is known; an axis unit is only
recommended ("multiscales" and "axes" metadata in the
[0.4 specification](https://ngff.openmicroscopy.org/specifications/0.4/index.html)). The time
increment of a TileConfiguration.txt time series (`t{nn}/` directories) is the interval a QPSC
acquisition recorded (`acquisition.time_lapse.interval_s` in the same `acquisition_metadata.json`),
so QuPath shows each timepoint in seconds: an OME-TIFF gets `TimeIncrement` in seconds, and an
OME-Zarr a time scale in seconds plus `TimeIncrement` in `OME/METADATA.ome.xml`. With no record,
or an interval of 0 (timepoints taken back to back), no increment is written, the OME-Zarr time
axis is a scale of 1 with no unit, and QuPath shows timepoint numbers. MicroManager input records
no time increment yet. The `.stitch-info.txt` record gives the increment and where it was read
from. Planes are written through as-is; for
MicroManager input, time points can be averaged and z-stacks max-projected first (below).

| Input layout | Z | T |
|---|---|---|
| TileConfiguration.txt + `z{nn}/` directories | preserved | -- |
| TileConfiguration.txt + `t{nn}/z{nn}/` directories | preserved | preserved |
| TileConfiguration.txt, flat (no z/t directories) | 2D (z=0) | 2D (t=0) |
| MicroManager, MMStack (planes are pages of one file per position) | preserved | preserved |
| MicroManager, single-plane TIFF series (one file per plane), Micro-Manager 2 or 1.4 | preserved | preserved |
| MicroManager, NDTiff (planes are pages of the stack files) | preserved | preserved |
| Filename[x,y], Vectra | 2D only | 2D only |
| Z/T **inside** a multi-page file stitched by TileConfiguration.txt | **collapsed** | **collapsed** |

Two limits worth stating plainly:

- **The Filename[x,y] and Vectra strategies are 2D only** -- they read the XY position of each
  tile and place it at z=0, t=0.
- **Outside MicroManager, Z and T inside a multi-page file are not expanded**: the
  TileConfiguration.txt strategy reads page 0. Export such data to the separate-file `z{nn}/` /
  `t{nn}/` layout. For MicroManager, see *Channels, z-slices and time points* under the
  MicroManager method for how each page's plane is found and what happens when it cannot be.

Directory names must be a `z` or `t` followed by digits and nothing else -- `z0`, `z00` and `z000`
all match, case-insensitively;
the two levels are matched independently, so `z{nn}/t{nn}/` nesting works as well as `t{nn}/z{nn}/`.

### Averaging time points and projecting z-stacks (MicroManager)

For acquisitions that take several frames at each position to average out noise, as SHG and other
laser-scanning modalities often do, and for z-stacks to be flattened by a projection (maximum,
minimum or mean intensity). These MicroManager layouts work: **separate image files per position**
(`<prefix>_MMStack_<label>.ome.tif` plus `_metadata.txt`) and the **single-plane TIFF series** (a
folder per position holding one `img_channelCCC_positionPPP_timeTTTTTTTTT_zZZZ.tif` per plane, or
Micro-Manager 1.4's `img_TTTTTTTTT_<channel>_ZZZ.tif`, and a `metadata.txt`), and **NDTiff** (an
`NDTiff.index` and `<prefix>_NDTiffStack*.tif`). Without this step, every channel, z-slice and time point is stitched as a plane
of its own (see [Z-stacks and time series](#z-stacks-and-time-series)).

When the selected folder's metadata reports more than one frame (for NDTiff, when its index lists
more than one `time` value; more than one `z` value for the z-stack option), the dialog shows
**Combine the N time points of each position**; more than one z-slice, **Combine the N z-slices of
each position**. Each is a dropdown of **None**, **Mean**, **Max Intensity** and **Min Intensity**;
the defaults are Mean over time and Max Intensity over z, and the choices are remembered. When
either is not None, in this order:

1. **Combine time points:** each channel and z-slice of each position is reduced over its frames,
   per pixel, to their mean, maximum or minimum. Sums for the mean are kept in double precision, so
   bright or saturated frames cannot overflow. With **None**, every time point is kept and the
   steps below are applied to each one on its own, so a C x Z x T acquisition projects to C x 1 x T.
   A time point the acquisition stopped part way through (a channel or slice missing) is left out,
   with any after it, and the record says so.
2. **Project z:** each channel's z-slices are reduced to their per-pixel maximum, minimum or mean.
   An NDTiff position that holds only some of the dataset's z-slices (a Magellan tile explored over
   its own z range) is reduced over the slices it has.
3. **Round:** values are rounded to the original bit depth only when written (8- or 16-bit stay 8-
   or 16-bit, clamped to the type's range; 32-bit float stays float).
4. **Write:** the result goes to a copy beside the acquisition folder, named after what was done:
   `_averaged`, `_tmax` or `_tmin` for the time points (mean, maximum, minimum), then `_ff` for a
   flat-field correction, then `_mip` (maximum), `_zmin` or `_zmean` for z, e.g.
   `<folder>_averaged_mip` or `<folder>_tmax_zmin`, in the same MicroManager layout:
   one `_MMStack_<label>.ome.tif` per position with one page per channel (and slice, when not
   projected, and time point, when not combined), or (single-plane series) one folder per position
   holding one file per written plane, named as its source file (the `time000000000` file when
   combined, the `z000` file when projected), or (NDTiff) an NDTiff dataset,
   `<prefix>_NDTiffStack.tif` and its `NDTiff.index`, written to the same specification it is read
   by: each image keeps the axes of its source image (its first time point's when combined, its
   first slice's when projected) without `time` when combined and without `z` when projected, and
   that image's metadata, so its position is placed as before. The `Summary` of each position's
   `_metadata.txt` / `metadata.txt` (NDTiff: the dataset's summary) has `Frames` 1 when combined
   (and `Slices` 1 when projected), and the stage coordinates and pixel size are kept. `Summary.Preprocessing` and `preprocessing.txt` record the source,
   the method (`TimeProjection` and `ZProjection` name the choices: `NONE`, `MEAN`, `MAX`, `MIN`),
   and the frame and slice counts (`FramesAveraged` and `SlicesMaxProjected` keep their names from
   before the other projections existed: they count the frames and slices combined, whatever the
   projection). The originals are not changed.
5. **Stitch:** that copy is stitched as usual. The output is named after it and written where the
   stitch would otherwise write; the `.stitch-info.txt` record has a *preprocessing* section.

Which channel, frame and slice a page belongs to is read the same way the stitch reads it: from the
MicroManager tag on every page, or, for a file without it, from the order of the `FrameKey-t-c-z`
entries in its sidecar (a `_1.ome.tif` continuation file carries on that order); in a single-plane
series from the file name, or the file's `Metadata-`, `Coords-` or (1.4) `FrameKey-` block; in NDTiff
from each image's axes in `NDTiff.index`. A file matching none of
these is refused rather than guessed. On a 500-position, 3-frame 16-bit SHG acquisition (512 x 512 tiles)
averaging took about 2 minutes over a network-mounted drive, and every averaged plane matched an
independent numpy mean exactly; projection is checked by unit tests on synthetic stacks and on two
real NDTiff z-stacks from the NDTiff test data (doi:10.5281/zenodo.7065552). `mm_mda_tcz_15`
(2 channels, 7 z, 8 t) averaged and projected, and projected alone, matched the values computed
from its pages at every sampled pixel; read with Micro-Manager's own Python reader (`ndstorage`
0.1.18), the averaged copy equals the mean over time, maximum over z, rounded half up, and the
projected one the maximum over z of each time point, at every pixel;
`Large_aborted` (2 channels, 16 z, 369 time points, the last stopped after 20 of its 32 images,
6 GB in two stack files) projected in 28 s, leaving that time point out. Positions with different frame or slice counts are each reduced over their own and
the record says so. A re-run overwrites a copy folder this step wrote (including one 0.7.9's frame
averaging wrote), and refuses one that holds anything else. RGB frames are not supported.

</details>

<details>
<summary><b>Performance and memory</b> -- what it costs, and the tile sizes that suit it</summary>

## Performance and memory

### Memory management
- **Large Datasets**: Use higher downsample values (2x, 4x) for initial processing
- **RAM Usage**: Monitor memory usage; increase JVM heap size if needed:
  ```bash
  java -Xmx16G -jar QuPath.jar
  ```

### Processing speed
- **Parallel Processing**: Extension automatically uses multiple CPU cores
- **Tile headers**: each tile's size is read from its TIFF header, up to 8 files at a time, and remembered for the QuPath session while the file is unchanged, so a registration solve and the stitches after it read each header once. On 5 channel folders of 1810 tiles on a Windows drive seen from WSL, a solve over all five plus five stitches spent 4.8-5.7 s reading sizes, against 208-331 s in 0.9.1
- **SSD Storage**: Use SSD drives for input/output to improve I/O performance
- **Network Storage**: Avoid network drives for temporary processing

### Time left
Every stitch logs where it is and how long it has left, at each step and every five minutes in
between, for example:

```
Stitching '90.0': writing the image (90.0), 34% of this step, about 1 h 12 min left (ends about 14:05)
```

The estimate counts what each step has to do: tile headers to read (one per tile), overlap pixels
to compare when registration solves (tiles, overlap and tile size), and uncompressed bytes to write
across every pyramid level (image size, channels and bit depth; compression sets the speed per
byte). Before a step has run 30 seconds it is costed at the speed earlier stitches on this computer
reached with the same compression (the defaults come from a 2,381-tile PPM stitch with J2K), and
says "not measured yet". After that the step's own speed over the last ten minutes is used, and
the steps still to come are slowed down by the same factor, which covers other stitches running
at the same time and slow disks. Each finished stitch updates the remembered speeds.

Scripts and other extensions get the same numbers with
`StitchingConfig.setProgressListener(progress -> ...)`; each `StitchProgress` carries the step, how
much of it is done, the seconds left (`NaN` while unknown) and whether that figure is measured yet.

### Disk space while writing an OME-TIFF
For an 8- or 16-bit image, RGB included, the zoomed-out pyramid levels are made from a staged,
uncompressed copy of the level before, kept in a hidden folder `.t2p-level-staging-<id>` beside the
output while it is written. Full resolution is composited once; without the copy every zoomed-out
level composited the mosaic again and cost about as much as full resolution. The folder is deleted
when the write ends, whether it succeeds or fails, and when QuPath is closed during a write; one
left by a crash or a killed QuPath is deleted by the next stitch into the same folder (it holds a
`lock` file and is safe to delete by hand when no stitch is running).

Before writing, the free space on the output's drive is checked against

`staged levels + 512 MiB`, where

- *staged levels* = the largest `S(L) + S(L+1)` over the levels, with
  `S(L) = planes x floor(W / 2^L) x floor(H / 2^L) x bytes per sample` for each zoomed-out level
  `L >= 1` (0 for full resolution, and for a level a merged source file already holds); an RGB
  image is one plane of 3 bytes per pixel. For a
  stitch this is `S(1) + S(2)`, about 0.31 x the uncompressed full-resolution plane set; planes =
  channels x z-slices x time points;
- other stitches staging at the same time on the same drive count with what they need.

The output file itself is not counted: it is the same file either way, so the drive needs room for
it whether the levels are staged or not.

Example: a 101,864 x 87,085 px 16-bit channel stages at most 5.5 GB (4.4 GB + 1.1 GB) and the check
asks for about 6.1 GB free (5.5 + 0.5); four such channels stitched at once ask for about 24.3 GB.
A 111,932 x 97,619 px RGB image (a 2,381-tile PPM angle at 20x) stages at most about 10.2 GB
(8.2 + 2.0) and asks for about 10.8 GB.
The drive still needs room for the output files as well, as it always did.

With less free space than that the image is still written, the old way (each zoomed-out level from
full resolution through QuPath's tile cache, the same pixels, several times slower), and a
**WARNING** says so in the log, at the top of the result window and in the `.stitch-info.txt`
record. RGB images always take that path, without that warning; OME-ZARR already makes each level from
the written level before and needs no staging.

### Tile size recommendations
- **Small Tiles** (< 2048px): Fast processing, more metadata overhead
- **Large Tiles** (> 8192px): Slower processing, less overhead
- **Optimal Range**: 2048-4096 pixels per tile dimension

</details>

## Rebuild pyramid levels

**Extensions > Tiles to Pyramid > Rebuild pyramid levels...** repairs 16-bit OME-TIFFs stitched with
0.2.0 through 0.7.10, whose zoomed-out levels hold only 8 bits (every value a multiple of 257; in
QuPath, black/gray/white posterization once zoomed out and a histogram of a few spikes).

1. Choose one or more `.ome.tif` files.
2. Each is checked first by sampling its first zoomed-out level: *damaged*, *not damaged*, or *not
   affected* (RGB or 8-bit images, or no zoomed-out levels). Only damaged files are offered.
3. Each damaged file is written to a new `<name>_rebuilt.ome.tif` beside it. Full resolution is
   copied unchanged; every zoomed-out level is made again from it by averaging (the empty, zero
   canvas left out, as a new stitch does), LZW-compressed. The
   original is not touched. A `<name>_rebuilt.stitch-info.txt` records the rebuild and carries the
   original stitch record.

To use the result in a QuPath project, add the new file, or replace the original with it once
QuPath has closed the image. On the LC-PolScope test data a 31,623 x 14,951 retardance image took
94 s, and a 17,065 x 10,043 SHG image 51 s, on a local disk.

![A 16-bit retardance mosaic stitched with 0.7.10 at full resolution, one level zoomed out, and its histogram](documentation/images/0.8.0-16bit-pyramid-fix.png)

<details>
<summary><b>Troubleshooting</b> -- common failures, debug logging, what to check first</summary>

## Troubleshooting

### Common issues

#### "No valid tile configurations found"
- **Cause**: Directory structure doesn't match expected format
- **Solution**: Verify subdirectory naming and tile file patterns
- **Check**: Enable debug logging to see which directories are processed

#### "Could not retrieve dimensions for image"
- **Cause**: Corrupted or unsupported image format
- **Solution**: Verify TIFF files are valid and readable
- **Check**: Test individual files in QuPath or ImageJ

#### "Mismatch between tile configuration file names"
- **Cause**: TileConfiguration.txt references files not present in directory
- **Solution**: Ensure all referenced files exist and names match exactly
- **Check**: Case sensitivity on Linux/macOS systems

#### "Not enough free disk space beside the output to stage the pyramid levels"
- **Cause**: The output's drive has less free space than the staged levels and a 512 MiB margin need (see *Disk space while writing an OME-TIFF* under Performance and memory)
- **Effect**: The image is written anyway, with the same pixels; only its zoomed-out levels take longer
- **Solution**: Free space on that drive, write to a larger drive, or stitch fewer channels at once

#### More sub-folders stitched than intended
- **Cause**: The sub-folder text selects every sub-folder whose name *contains* it, and each match produces its own output
- **Solution**: To stitch one folder, select that folder itself and leave the sub-folder text empty. Otherwise use text that only the wanted folders contain
- **Example**: "5.0" matches both "5.0" and "-5.0"

#### Out of Memory Errors
- **Cause**: All acquisitions use the memory-efficient direct stitcher, whose footprint is set by the chunk being written rather than by the tile count. Measured on 1024 px 16-bit tiles at 10% overlap, a 169-megapixel mosaic completes in a 128 MB heap and a 32-megapixel one in 96 MB, so running out of memory here usually points at the JVM configuration or at something else in the same JVM rather than at the mosaic being too large.
- **Solution**: Increase JVM heap size if needed, use higher downsample values for initial processing, or reduce the number of concurrent operations. The direct stitcher's bounded memory usage should handle most configurations.
- **Command**: `java -Xmx16G -jar QuPath.jar`

#### "The tiles overlap by X% x Y%, which no acquisition is set up to do"
- **Cause**: Real acquisitions use 5–20% tile overlap. An overlap of 45% or more in either axis is so rare that it almost always means the pixel size is wrong — too large a value packs the tiles together. A stitched polarized set at 4× the intended pixel size produced 76% overlap where the acquisition used 10%. The opposite error, a pixel size too small, shows as neighbors 10% of a tile or more apart, with empty bands between them.
- **What happens**: The stitch succeeds and the image is written, but the **Tiles to Pyramid - Result** window shows **WARNING** at the top, named after its image (`DAPI: ...`), with the overlap percentage and the pixel size that was used.
- **Solution**: Check your pixel-size setting. The source label shows where it came from (MicroManager metadata, manual entry, or measured from tiles). For MicroManager methods, you can click **"Measure from tiles..."** to compute the correct pixel size from the overlap itself. Re-stitch with the correct pixel size.
- **What to check first**: Verify that you selected the right acquisition folder and the right stitching method. A MicroManager acquisition selected with a TileConfiguration.txt method, or a polarized set's metadata read as MicroManager, are common mistakes.

### Debug logging
Enable detailed logging by setting log level to DEBUG:
```properties
# In QuPath logging configuration
logger.qupath.ext.basicstitching=DEBUG
```

### Validation steps
1. **File Integrity**: Verify all input TIFF files open correctly
2. **Coordinate Extraction**: Check log output for parsed coordinates
3. **Directory Matching**: Confirm subdirectories match the filtering criteria
4. **Output Verification**: Open resulting OME-TIFF in QuPath to verify stitching quality

</details>

<details>
<summary><b>API and development</b> -- core classes, extension points, building and contributing</summary>

## API and development

### Core classes

#### `StitchingWorkflow`
Main orchestration class for stitching operations.

**Key Methods:**
- `run(StitchingConfig)`: Execute workflow, returns last successful output path (backward compatible)
- `runDetailed(StitchingConfig)`: Execute workflow, returns detailed `StitchingResult` with per-subdirectory success/failure tracking

**Example - Backward Compatible (Single Output):**
```java
StitchingConfig config = new StitchingConfig(
    "Filename[x,y] with coordinates in microns",
    "/path/to/input",
    "/path/to/output",
    "LZW",
    0.5,
    1.0,
    ".",
    1.0,
    StitchingConfig.OutputFormat.OME_TIFF
);
String lastPath = StitchingWorkflow.run(config);
```

**Example - Detailed Results (Multi-Angle Workflows):**
```java
// For multi-angle acquisitions where one angle may legitimately fail
Logger logger = LoggerFactory.getLogger("stitch");
StitchingResult result = StitchingWorkflow.runDetailed(config);
if (result.hasAnyOutput()) {
    result.outputs().forEach(path -> logger.info("Stitched: {}", path));
}
if (result.failureCount() > 0) {
    logger.warn("Failed subdirectories: {}", result.failedSubdirs());
}
```

#### `StitchingResult`
Detailed result record returned by `runDetailed()`.

**Fields:**
- `outputs()`: List of successfully written file paths (insertion order preserved)
- `successCount()`: Number of successfully stitched subdirectories
- `failureCount()`: Number of failed subdirectories
- `failedSubdirs()`: Names of subdirectories that failed to stitch
- `failureReasons()`: For each failed subdirectory, in the same order, why it failed (for example `DAPI: OutOfMemoryError: Java heap space`)

**Convenience Methods:**
- `hasAnyOutput()`: Returns true if at least one subdirectory succeeded
- `lastOutput()`: Returns the last successful output path (for backward compatibility)

#### `StitchingConfig`
Configuration class for stitching operations.

**Typed Accessors for Output Filename:**
- `getOutputFilename()`: Retrieve the configured output filename base
- `setOutputFilename(String)`: Set the output filename base (preferred over direct field access)

#### Strategy Classes
- `FileNameStitchingStrategy`: Parse coordinates from filenames
- `TileConfigurationTxtStrategy`: Read ImageJ/Fiji tile configurations (and the `z{nn}/`/`t{nn}/` layouts)
- `VectraMetadataStrategy`: Extract Vectra TIFF metadata
- `MicroManagerMetadataStrategy`: Read MicroManager sidecar metadata (MMStack, single-plane TIFF series from Micro-Manager 2 or 1.4) or an NDTiff dataset
- `NdTiffDataset`: Read an NDTiff `NDTiff.index`: each image's axes, stack file and page, and its metadata
- `TileHeaders`: Tile width and height from the TIFF header, read on several threads and remembered per file for the session
- `AcquisitionRecord`: Values from a QPSC `acquisition_metadata.json` (the z-step)
- `MicroManagerPreprocessor`: Average each position's time points, then max-project its z-slices, into a copy before stitching (`run(source, output, Options)`, `shape(folder)`, `defaultOutput(source, options)`); see [Averaging time points and projecting z-stacks](#averaging-time-points-and-projecting-z-stacks-micromanager)

### Extension points
The extension supports custom stitching strategies by implementing the `StitchingStrategy` interface:

```java
public interface StitchingStrategy {
    List<TileMapping> prepareStitching(
        String folderPath,
        double pixelSizeInMicrons,
        double baseDownsample,
        String matchingString
    );
}
```

Each strategy returns `TileMapping(file, region, subdirName, seriesIndex)`, where `region` is an
`ImageRegion` in output-pixel space (stage microns divided by pixel size, with any
`flipStitchingX`/`flipStitchingY` already applied).

### Development setup
```bash
git clone https://github.com/uw-loci/qupath-extension-tiles-to-pyramid.git
cd qupath-extension-tiles-to-pyramid
./gradlew build
./gradlew test
```

### Code style
- Follow standard Java conventions
- Add comprehensive logging for debugging
- Include unit tests for new functionality
- Update documentation for API changes

</details>

## License

This project's own source is licensed under the Apache License 2.0 - see the [LICENSE](LICENSE) file for details.

Note that this is a QuPath extension and is built to run inside QuPath, which is licensed under the [GPL v3](https://www.gnu.org/licenses/gpl-3.0.html). The Apache-2.0 license applies to this extension's new, independently written code (which uses QuPath's public API and does not subclass or copy QuPath core classes). A distribution that bundles this extension together with QuPath - including the combined "fat" jar that ships QuPath dependencies - is a combined work conveyed under the terms of the GPL.

## Support

- **General support and feature requests**: post on the [image.sc forum](https://forum.image.sc/) with the `#qupath` tag and mention `@Mike_Nelson` to flag the topic for my attention
- **Bug reports**: file via [GitHub Issues](../../issues)
- **Discussions**: [GitHub Discussions](../../discussions)

## Acknowledgments

The stitching approach in this extension originated with Pete Bankhead's QuPath script for merging TIFF fields of view into a single pyramidal OME-TIFF ([gist](https://gist.github.com/petebankhead/b5a86caa333de1fdcff6bdee72a20abe)), which is where the idea of reading tile positions from TIFF metadata started.

This extension evolved from the earlier `uw-loci/BasicStitching` and `uw-loci/basic-stitching` extensions; the stitching code was ported to Java and substantially extended (direct tile stitcher, OME-ZARR output, additional metadata strategies).

The OME-ZARR writing approach was informed by Leo Leplat's ZARR implementation in QuPath core (`qupath.lib.images.writers.ome.zarr`) and the [qupath-extension-stitching](https://github.com/qupath/qupath-extension-stitching).

The pyramidal OME-TIFF writer (`DirectTiffOutputWriter`) is an independent implementation written against the Bio-Formats `TiffWriter` API; it does not derive from QuPath's `OMEPyramidWriter` (it was written to avoid a silent edge-tile pyramid-corruption issue in that writer and references only its public `CompressionType` enum).

## AI-Assisted Development

This project was developed with assistance from [Claude](https://claude.ai) (Anthropic). Claude was used as a development tool for code generation, architecture design, debugging, and documentation throughout the project.

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for the release history.
