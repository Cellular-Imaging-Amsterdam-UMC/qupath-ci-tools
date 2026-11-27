# CI Tools for QuPath

A tabbed workspace for microscopy tools. The **Compare** tab shows two images
from the same QuPath project using a draggable divider.

## Compare project images

1. Select two image rows in the Project tab using Ctrl-click or Cmd-click.
2. Right-click the selection and choose **Compare images…**. You can also use
   **Extensions → CI Tools → Compare images…**.
3. Drag the divider or use the slider below the images. Pan by dragging either
   side and zoom with the scroll wheel. These actions apply to both images.

The extension menu can also open Compare with empty selectors. Choose the left
and right project images and click **Compare**. The window uses QuPath's tiled
renderers and the images' saved display settings. Images share pixel
coordinates from their upper-left corner. Use aligned images for before/after
comparisons. Z and time controls appear when the selected images have those axes.

## Install and build

Requires QuPath 0.7.0. Put the [release JAR](https://github.com/Cellular-Imaging-Amsterdam-UMC/qupath-ci-tools/releases)
in your QuPath extensions folder and restart QuPath.

Build with JDK 25 and `./gradlew jar` (Windows: `.\gradlew.bat jar`).
The JAR is written to `build/libs`.

The Windows caption icon helper is adapted from CI Deconvolve for QuPath,
© 2024–2025 Cellular Imaging, Amsterdam UMC, under the [MIT license](licenses/CI-Deconvolve.txt).
