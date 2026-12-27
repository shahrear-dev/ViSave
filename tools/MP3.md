# Optional MP3 export

Run `bash tools/build-mp3.sh` from a Linux x86-64 Android build host with the Android NDK installed before building ViSave. The build checks the source digest, compiles the encoder for the two ARM targets and the x86-64 test emulator, and packages the license. The MP3 bridge is a separate shared library. Rebuild it with a compatible LAME source to replace the encoder, then reassemble and sign the app. No native decoder or FFmpeg is bundled.

The bridge in mp3_bridge.c and the LAME library are provided under the GNU Lesser General Public License version 2.1 or later. LAME is copyright the LAME project contributors. This software is distributed without warranty. See [LAME](https://lame.sourceforge.io/), the [corresponding unmodified source archive including COPYING](https://deb.debian.org/debian/pool/main/l/lame/lame_3.100.orig.tar.gz) and LAME-COPYING.txt in the APK assets. The bridge source and complete native build script are in this directory.
