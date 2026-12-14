# GPU backend — engineering notes

PAT's parser, arithmetic and resource management are CPU code. The drawing programs share a raster canvas. The CPU turns each primitive into inclusive rectangles (diagonals become pixels; ellipses become spans; gradient lines get a computed color). The GPU backend uses a bounded plan, represented by 5 uint32 values per rectangle: x0,y0,x1,y1,ARGB. Each GLSL invocation handles one pixel and scans rectangles in reverse draw order. The first covering rectangle wins, or the background. Results are identical to the CPU's ordered replacement semantics, including zero and partial alpha.

The GLSL 4.30 kernel uses two shader storage buffers. A compute program is compiled/link-checked on demand, then reused for a reload and deleted after it. The adapter borrows two free indexed SSBO bindings and restores the current program and generic buffer binding. Dispatch is followed by a memory barrier and readback. The OpenGL error flag is checked after readback (an unrelated pending GL error can cause conservative CPU fallback). This is an experimental acceleration path; actual performance and interaction with rendering mods require game tests.

There is no persistent GL buffer or shader tied to Minecraft's atlas and no custom renderer. There is no vendor-specific CUDA/ROCm, native Vulkan or OpenCL implementation. On GL 4.3-capable NVIDIA, AMD and Intel drivers it should be eligible, but only hardware tests confirm compatibility. If no current context exists on the resource-loading thread, no GL context is created or switched; CPU fallback is safe. The game itself can subsequently upload the normal PNG via any renderer it supports.

The GPU algorithm has worst-case work O(pixels × rectangles); the CPU rasterizer instead paints rectangle spans directly. Auto mode therefore uses conservative bounds and thresholds, and plans above 65,536 rectangles revert to direct CPU drawing. This is not a claim that GPU always accelerates 16×16 textures. Readback and driver overhead often outweigh compute at small sizes. A real benchmark (cold/warm load, CPU/auto/gpu, texture count, dimensions, driver) must inform later optimization.

## Reproducible shader test (Linux)

```sh
python3 scripts/test-shader.py
# To explicitly exercise Mesa software:
LIBGL_ALWAYS_SOFTWARE=1 python3 scripts/test-shader.py
```

The script uses Python ctypes and EGL; no packages besides system EGL/OpenGL. It compiles the very same shader file shipped with the mod and compares 120 randomized images with a reference rasterizer, including alpha and overlaps. It is not a Java/LWJGL or Minecraft integration test. The recorded result is Mesa llvmpipe 4.5 software, not physical hardware.

## Verify in a consuming project

Use a development instance that loads a mod with PAT sources. Set `-Dpat.backend=gpu -Dpat.cache=false -Dpat.verifyGpu=true` on the game JVM. When a consuming mod is present in the PAT development instance, the equivalent command is

```sh
./gradle-local.sh runClient -PpatBackend=gpu -PpatCache=false -PpatVerifyGpu=true
```

Check `GL compute frames` in `latest.log`; nonzero is required to claim the game GPU path was executed. Check the renderer name too; llvmpipe is software. The flag `pat.verifyGpu=true` performs per-frame CPU comparison so this mode is a correctness test, not a performance benchmark. With no GL context or unsupported driver, the log explains the fallback and the CPU result must still be correct.
