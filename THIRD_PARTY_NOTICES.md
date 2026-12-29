# Third-party notices

## tiny-ava speech engine source

Copyright Mehdi Allahyari / OncillaAI. Portions of the Kotlin speech-engine source are adapted from https://github.com/mallahyari/tiny-ava and distributed under the Apache License, Version 2.0. The Persian-only in-app integration in this repository is modified from the upstream Android implementation. A copy of the Apache-2.0 license is provided at `third_party/licenses/TINY_AVA_APACHE_2.0.txt`.

## tiny-ava v2 model weights

The `tiny-ava-v2.onnx` model weights are identified by the upstream project as CC BY 4.0. Required attribution:

**Powered by tiny-ava (Mehdi Allahyari / OncillaAI)** — https://huggingface.co/mehdi-hf/tiny-ava

Model source: https://github.com/mallahyari/tiny-ava

## Persian G2P model

The `g2p_encoder.onnx` and `g2p_decoder.onnx` assets originate from the upstream `persian-g2p-tiny` model, identified by the tiny-ava project as MIT-licensed: https://huggingface.co/mehdi-hf/persian-g2p-tiny

## ONNX Runtime for Android

Runtime dependency: `com.microsoft.onnxruntime:onnxruntime-android:1.20.0`. ONNX Runtime is distributed under the MIT License: https://github.com/microsoft/onnxruntime/blob/main/LICENSE.

Refer to the upstream projects for complete license terms, model cards, and attribution requirements.

## Local language model and inference runtime

- **Qwen3-0.6B GGUF (Q4_0)** is downloaded from https://huggingface.co/ggml-org/Qwen3-0.6B-GGUF. The model repository identifies the model as Apache-2.0 licensed. The model weights are not embedded in this source repository or APK; the app downloads the public GGUF file directly on first use.
- **llama.kt** is an Apache-2.0 Kotlin/JNI Android binding for llama.cpp: https://github.com/tensai-app/llama.kt
- **llama.cpp** is distributed under the MIT license: https://github.com/ggml-org/llama.cpp

Users should consult the linked upstream model cards and source repositories for complete license terms.
