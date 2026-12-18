"""Generate original turbulence and density masks for IA's soft exhaust sprites."""
from pathlib import Path
import numpy as np
from PIL import Image

rng = np.random.default_rng(427)
N = 192
y, x = np.mgrid[-1:1:complex(0, N), -1:1:complex(0, N)]
atlas = np.zeros((N*4, N*4, 4), dtype=np.uint8)


def noise(size):
    grid = rng.standard_normal((size, size)).astype('f')
    return np.asarray(Image.fromarray(grid).resize((N, N), Image.Resampling.BICUBIC))


for i in range(16):
    # Soft shoulders with a scalloped silhouette. No opaque borders between cells.
    density = sum(noise(5 << j) * (0.54**j) for j in range(6))
    r = np.hypot(x, y)
    base = np.clip((.755 - r + .105*density) * 2.35, 0, 1)
    opacity = base*base*(3-2*base) * np.clip((.97-r)*7, 0, 1)
    opacity *= np.clip(.86+.1*density, .25, 1)
    light = np.clip(.9 + .10*y + .044*density - .07*r - .65*np.gradient(density,axis=0), .53, 1.)
    tile = atlas[i//4*N:i//4*N+N,i%4*N:i%4*N+N]
    tile[:,:,:3] = (light[...,None] * 255).astype('uint8')
    tile[:,:,3] = (opacity*255).astype('uint8')

# Stable material signature for RocketFlow after Oculus has cleared entityId.
# Preserve the original two tile-centre alpha values across resampler versions.
atlas[N//2, N//2, 3] = 246
atlas[N//2, N+N//2, 3] = 192

target = Path(__file__).resolve().parents[1]/'forge/src/main/resources/assets/immersiveastra/textures/effect/launch_vapor.png'
Image.fromarray(atlas).save(target)
