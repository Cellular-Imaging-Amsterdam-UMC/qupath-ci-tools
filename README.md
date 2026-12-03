# CI Tools for QuPath

[QuPath CI catalog and documentation](https://cellular-imaging-amsterdam-umc.github.io/qupath-ci-catalog/)

A tabbed workspace for microscopy tools. The **Compare** tab shows two to four
images from the same QuPath project in the main QuPath viewer.

## Compare project images

1. Select two to four image rows in the Project tab using Ctrl-click or Cmd-click.
2. Right-click the selection and choose **Compare images…**. You can also use
   **Extensions → CI Tools → Compare images…**. QuPath may ask to save the current image. The dialog closes when the viewer comparison is ready.
3. Drag the handles in the viewer or use the sliders. Two images appear side by
   side. With three images, the third spans the bottom row. Four images fill the
   four quadrants. For manual comparisons of three or four images, both sliders
   are also available in the Compare dialog.
4. Pan, zoom or rotate with the QuPath viewer controls. Choose **Fit** to fit
   all the images, and **Close** to return to the first image. QuPath's
   **Brightness/Contrast** controls apply to images with matching channels.

To choose images manually, open the extension menu with no image rows selected.
Set the image count and the image for each position, then click **Compare**.
The dialog scrolls when its controls need more than 70% of the available screen height.
The extension uses QuPath's tiled renderer and shared image cache. Pyramidal
images such as whole slides retain their resolution levels.

Images share pixel coordinates from their upper-left corner. Use aligned images
for before/after comparisons. Z and time controls appear when the selected
images have those axes. If one image has fewer slices or time points, it stays
at its last available plane when you move further.

## Calibration

Open **Extensions → CI Tools → Calibration…**. Set X and Y pixel size in
micrometers for the active image. Optionally set Z spacing in micrometers
and the time interval in seconds. Empty optional fields retain the existing
metadata. Apply the calibration and save the image data to keep it in the project.
The **Calibration** workflow step applies and saves the same settings on all
its input project entries.

## Install and build

Requires QuPath 0.7.0. Put the [release JAR](https://github.com/Cellular-Imaging-Amsterdam-UMC/qupath-ci-tools/releases)
in your QuPath extensions folder and restart QuPath.

Build with JDK 25 and `./gradlew jar` (Windows: `.\gradlew.bat jar`).
The JAR is written to `build/libs`.

The Windows caption icon helper is adapted from CI Deconvolve for QuPath,
© 2024–2025 Cellular Imaging, Amsterdam UMC, under the [MIT license](licenses/CI-Deconvolve.txt).
