---
name: qupath-ci-tools
description: Set physical image calibration and compare project images in QuPath.
---

# Tools

Use the CI Tools Compare dialog or Project context menu. The viewer shares navigation and uses split dividers to compare project images. Its current Compare operation is interactive. Use dedicated processing extensions when a workflow needs to produce an image set.

Use Calibration for the active image or a CALIBRATION workflow step for project images. Specify positive x and y pixel sizes in micrometers, with optional z spacing (µm) and frameSeconds (seconds). Blank optional entries preserve the existing metadata.
