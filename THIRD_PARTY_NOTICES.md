# Third-Party Notices

Portions of this software were originally contributed under the MIT License prior to 2026-05-12. Those contributions remain licensed under the MIT License, and the notice below is preserved as required.

## MIT License

Copyright (c) 2024-2026 Theo Vilardo and PixelPlayer contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.

## Contributors

The following contributor names were generated from the Git history through `ceec1bb9^`, with obvious aliases consolidated and automated accounts omitted:

- Theo Vilardo
- lostf1sh
- Dhruv Varia
- serein-213
- adlifarizi
- rebornloki-dev
- Amonoman
- Dae Euhwa
- BeanVortex
- Colby Cabrera
- VoidX3D
- Ayaan Hussain
- imoyy
- starry-shivam
- Sjoerd Vermeulen
- Clyde Ho
- Claudio Gratton
- Mazen Natour
- Dexter Reed
- Kainoa Kanter
- Ravishanker
- Silke pilon
- lijinkang
- raplivx
- Luis Vervaet
- Sincere-Bhattarai
- faraz152
- mirkiv
- AJ
- Héctor Luis
- Jakob Moen Bekken
- Jared Stemper
- Jean-Baptiste
- Linus
- OpenSource Guy
- Rahul Sharma
- Rishit
- Ryan
- T. Stark
- Zeus-990
- chen
- danZiKr1
- jair1c
- ori
- Неважно

## On-device AI components (v2.0.0)

### ONNX Runtime

- Component: `com.microsoft.onnxruntime:onnxruntime-android` (bundled in both `full` and `lite` builds)
- License: MIT License — Copyright (c) Microsoft Corporation
- Source: <https://github.com/microsoft/onnxruntime>
- Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.

### Spleeter (2stems model, vocal separation)

- Component: model weights downloaded at the user's request from the community ONNX export `csukuangfj/sherpa-onnx-spleeter-2stems` (Hugging Face); original model by Deezer Research
- License: MIT License — Copyright (c) 2019 Deezer Research
- Source: <https://github.com/deezer/spleeter>
- The model is not redistributed with the app; it is downloaded only after the user confirms, and remains under its original MIT terms.

### Depth Anything V3 Small (cover depth model)

- Component: model weights downloaded at the user's request from `onnx-community/depth-anything-v3-small` (fp32) and `en970/depth-anything-v3-small-onnx` (fp16 export, Apache-2.0) on Hugging Face; original model by the Depth Anything 3 authors
- License: Apache License 2.0 — Copyright (c) 2025 The Depth Anything 3 authors
- Source: <https://github.com/ByteDance-Seed/Depth-Anything-3>
- Licensed under the Apache License, Version 2.0; you may obtain a copy of the License at <https://www.apache.org/licenses/LICENSE-2.0>. The model is not redistributed with the app; it is downloaded only after the user confirms.
