# Rocket Audio Credits

`assets/immersiveastra/sounds/rocket/ignition.ogg`, `burn.ogg`, and `cabin.ogg`
are derivatives of the NASA STS-131 launch recording:

- Source file: https://www.nasa.gov/wp-content/uploads/2015/01/590189main_ringtone_131_launchNats.mp3
- Collection: https://www.nasa.gov/historical-sounds/
- Media usage guidance: https://www.nasa.gov/nasa-brand-center/images-and-media/

The unmodified download is retained at
`.local-cache/audio-sources/nasa-sts131-launch-original.mp3`. Regenerate the
assets with `python tools/build_rocket_audio.py`.

The ignition and burn assets are time crops of the STS-131 launch audio. The
cabin asset is the burn loop with a 600 Hz low-pass filter. These are **STS-131
Space Shuttle launch sounds**, not authentic Saturn V F-1 or J-2 engine
recordings, and they are not presented as such.

`separation.ogg` and `rcs.ogg` are original synthesized effects (a damped
metallic impulse and a valve click with a filtered noise puff). They are not
NASA recordings. The STS-132 landing-gear candidate was deliberately not used
as a genuine staging sound.

NASA media is generally not subject to copyright in the United States. NASA is
acknowledged here as the source of the adapted launch audio. Nothing in this
project implies NASA endorsement or uses NASA logos.

Every generated asset is mono Ogg Vorbis at 44.1 kHz and was checked by full
ffprobe frame decoding plus measured decoded peak level against its ceiling.
These automated decode and level checks are not listening verification: they do
not confirm subjective sound quality, loop smoothness, or in-game balance.
