# Tiles to Pyramid developer glossary

One name per concept in new code, comments and docs. The project-wide rules are in
`agents/extension-team/shared/NAMING_AND_CONCEPTS.md` (QPSC monorepo); this file adds the terms
specific to Tiles to Pyramid and lists the names that must not change. The *replaces* column lists
spellings still found in the code; rename them only when the file is being changed for another
reason. Nothing in the last section is ever renamed.

## Terms

| Concept | Use | Replaces |
|---|---|---|
| Tile | one camera field as a file (or one plane of a multi-plane file) with a position | "image" for a tile; "frame" |
| Mosaic | the stitched whole built from the tiles of one folder | "montage" |
| Stitching method | how tile positions are found: `TileConfiguration.txt`, file names, Vectra tags, Micro-Manager metadata (`StitchingStrategy`) | "mode" |
| Position | where a tile sits, in stage microns as read and in output pixels once divided by the pixel size | "offset" for a nominal position |
| Nominal position | the position the metadata gives | "expected", "stage" position |
| Registration | measuring the shift between overlapping tiles and solving for positions (`registration/`); off by default | "alignment" (QPSC's word for slide to stage) |
| Edge | one pair of overlapping tiles in the registration graph | "pair", "seam" for the measurement |
| Seam | the visible join in the output where two tiles meet | "edge" for what is seen |
| Pixel size | microns per pixel of the tiles. Unknown stays unknown: no unit is written (see `ZarrOutputWriter`) and the dialog asks | a default pixel size |
| Length in um | `Um` suffix on our identifiers (`pixelSizeUm`, `zSpacingUm`); QuPath API names (`pixelSizeMicrons(...)`) stay | `...Microns`, `...InMicrons` |
| Downsample | the factor the output is written at relative to the tiles | "scale" |
| Preprocessing | the copy made of a Micro-Manager acquisition before stitching: time points and z-slices combined, flat-field applied | "conversion" |
| Projection | combining planes along time or z: `NONE`, `MEAN`, `MAX`, `MIN` (`PlaneProjection`) | "average frames", "max project" as separate switches |
| Channel merge | combining separately stitched single-channel images into one (`ChannelMerger`) | "combine", "stack" |
| Output format | `OME_TIFF` or `OME_ZARR` (`StitchingConfig.OutputFormat`) | "type" |
| Stitch record | the `.stitch-info.txt` written beside every output (`StitchInfoFile`) | "log" |
| Check before stitching | the per-image table shown before a batch (`StitchPreflight`) | "validation" |
| Canceled | `canceled` in prose, UI text and new identifiers | `cancelled` in text |

## Look-alikes that stay separate

| Pair | Difference |
|---|---|
| tile / plane | a field of view at one position / one channel, z or time image of that field |
| nominal position / registered position | from metadata / after the registration solve |
| pixel size / downsample | a property of the tiles / a choice for the output |
| `StitchingConfig` / `RegistrationSettings` | one stitch's inputs / the tuning of the registration step |
| stitch record / stitch result | the text file beside the output / the `StitchingResult` returned to the caller |

## Never change

These are contracts with saved preferences, files on disk, or another repository. A rename breaks
one of them. Add to them, do not rename or remove.

- **Preference keys**, all created in `preferences/TilesToPyramidPreferences` and
  `utilities/RegistrationPreferences`. Seven have no prefix and stay that way because users'
  saved settings hold them: `folderLocation`, `imagePixelSizeInMicrons`, `downsample`,
  `searchString`, `stitchingMethod`, `resolveOverlaps`, and the retired `compressionType` (now
  `basicstitching.compressionType`; QPSC owns the bare key). The rest are `basicstitching.dialog.*`
  and `basicstitching.registration.*`. The words stored in them are frozen too: the stitching
  method names, compression names, `OME_TIFF` / `OME_ZARR`, and the projection names.
- **The package `qupath.ext.basicstitching`** and the entry class named in
  `META-INF/services/qupath.lib.gui.extensions.QuPathExtension` (`MenuStartup`; it can change
  only together with that file, in one commit).
- **Classes and methods QPSC compiles against** (`qupath-extension-qpsc` resolves this extension
  from Maven local; check `grep -rn "import qupath.ext.basicstitching" ../qupath-extension-qpsc/src`
  before changing any of them):
  - `config.StitchingConfig`: its constructors' argument order (pixel size, downsample and z
    spacing are adjacent doubles, so a reorder still compiles), its public fields
    (`pixelSizeInMicrons`, `zSpacingMicrons`, `outputFilename`, `compressionType`,
    `outputFormat`) and `OutputFormat`.
  - `workflow.StitchingWorkflow`: `run(config)` and `solveRegistration(config, subdirs)`.
    `run` returns null on total failure and does not report warnings; `runDetailed` is the
    entry point that does, and is the one new callers should use.
  - `stitching.TileConfigurationTxtStrategy.flipStitchingX` / `flipStitchingY` (static flags).
  - `assembly.ChannelMerger.merge(...)`, `assembly.PyramidImageWriter.write(...)`,
    `assembly.direct.DirectTiffOutputWriter.write(...)`.
  - `utilities.UtilityFunctions.getUniqueFilePath` and `getCompressionType`.
  - `utilities.RegistrationPreferences.toSettings()` (which is why that class stays in
    `utilities/`).
  - `workflow.StitchInfoFile` (`SUFFIX`, `moveWith`, `append`, `Section`).
  - the value types `registration.RegistrationMode`, `RegistrationReference`,
    `RegistrationSettings` and `TileRegistrationSolution`.
- **Files this extension reads**: `TileConfiguration.txt` (ImageJ/Fiji layout), and
  `acquisition.pixel_size_um` in the `acquisition_metadata.json` QPSC writes beside the tile
  folders.
- **Files and names this extension writes**: the stitch record suffix `.stitch-info.txt` and its
  section and field labels (QPSC appends to it and other tools read it); the preprocessing copy
  suffixes `_averaged`, `_tmax`, `_tmin`, `_ff`, `_mip`, `_zmin`, `_zmean`; the `TimeProjection`
  and `ZProjection` fields in the copy's records; the OME-Zarr layout (`s<level>` datasets,
  axis names).
- **Scripts**: `scripts/registration_probe.groovy` and users' own scripts reach
  `RegistrationPreferences` and the classes above by name.
