Sources for Velo's program icons

The original Emacs, htop, Helix (hx), PHP and Vim SVGs are available here as
plain text. Each work retains its own license, including the right to modify and
redistribute it under that license. Velo does not impose additional restrictions
on these works. The source URLs, authors, changes and licenses are in Program logos.

Obtain the exact bytes without a network connection by opening the installed APK
as a ZIP archive and extracting assets/notices/third-party/artwork/sources/.
The .svg.txt files contain the complete publisher SVGs. Remove only the final
.txt extension when using them in an editor. The corresponding license texts
are in the adjacent texts/ directory.

To reproduce the Emacs and htop conversions, keep the original filenames.
Use a fresh working directory with the Python dependencies in render.py.txt.
Run python /path/to/render.py.txt. The script reads the two adjacent masters
and creates the five density-specific versions of each icon under res/.
It does not download anything or replace existing files.

The other three sources are converted to Android vectors. The official PHP
letter paths are displayed without the oval or outlines. That adaptation is
available under CC BY-SA 4.0. The Helix and Vim geometry is unchanged.

The conversion tools and instructions for each published Velo version are also
available under tools/rex-icons/ in the matching source tree at
https://github.com/yhzion/velo-android/releases
Select the same release tag as the installed app. Each master is identified
by its SHA-256 in tools/rex-icons/shapes.json. Keep its notices and the license
for that work with any redistributed version.
