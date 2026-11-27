# CI Tools for QuPath

A tabbed workspace for microscopy tools. The **Compare** tab shows two images
from the same QuPath project in the main QuPath viewer using a draggable divider.

## Compare project images

1. Select two image rows in the Project tab using Ctrl-click or Cmd-click.
2. Right-click the selection and choose **Compare images…**. You can also use
   **Extensions → CI Tools → Compare images…**.
3. Drag the divider in the viewer or use the slider above the image. Use the
   QuPath viewer controls to pan, zoom or rotate both images. Choose **Fit**
   to fit the comparison, and **Close** to return to the left image.
   The names appear above the slider. QuPath's **Brightness/Contrast** controls
   apply to both images when their channels match.

To choose images manually, open the extension menu with fewer than two images
selected, set the left and right images in the **Compare** tab, and click
**Compare**. The extension uses QuPath's tiled renderer and shared image cache.
Pyramidal images such as whole slides retain their resolution levels.

Images share pixel coordinates from their upper-left corner. Use aligned images
for before/after comparisons. Z and time controls appear when the selected
images have those axes. If one image has fewer slices or time points, it stays
at its last available plane when you move further.

## Install and build

Requires QuPath 0.7.0. Put the [release JAR](https://github.com/Cellular-Imaging-Amsterdam-UMC/qupath-ci-tools/releases)
in your QuPath extensions folder and restart QuPath.

Build with JDK 25 and `./gradlew jar` (Windows: `.\gradlew.bat jar`).
The JAR is written to `build/libs`.

The Windows caption icon helper is adapted from CI Deconvolve for QuPath,
© 2024–2025 Cellular Imaging, Amsterdam UMC, under the [MIT license](licenses/CI-Deconvolve.txt).
