# Artcava — Installation Guide

Artcava is a Linux terminal-based music experience built with Python. It combines real-time audio visualization, synchronized lyrics, audio controls, customizable themes, and interactive decorations into one terminal application.

Designed to run inside the Kitty terminal, Artcava turns your terminal into a customizable music experience.

---

## Features

- **Real-Time Audio Visualization** — Visualizes audio as music plays.
- **Multiple Visualization Modes** — Switch between Bars and Mirror visualizers.
- **Album Artwork Colors** — Automatically generates visualizer colors from album artwork.
- **Custom Color Themes** — Choose existing color presets or create and manage your own palettes.
- **Synchronized Lyrics** — Retrieves timed lyrics through LRCLIB.
- **Animated Lyrics** — Choose between Fade, Slide, Karaoke, and Lively animations.
- **Lyric Font Styles** — Customize how lyrics appear on screen.
- **Audio Controls** — Adjust master volume, bass boost, midrange, treble, and individual EQ bands.
- **Interactive Progress Bar** — Click or drag to seek through a song.
- **Music Playback Controls** — Control playback and navigate between tracks.
- **Decorations** — Add, move, and resize images and GIFs on screen.
- **Water Reflection** — Add a reflection effect beneath visualizer bars.
- **Beat Effects** — Add visual effects that respond to music.
- **Customizable Settings** — Adjust the experience and save your preferences.
- **Kitty Graphics Support** — Uses Kitty's graphics protocol for terminal decorations and transparency.

---

## 1. Requirements

Before installing Artcava, make sure you have:

- Linux
- Python 3
- Kitty terminal
- NumPy
- Pillow
- playerctl
- PulseAudio utilities (provides `parec`)
- An MPRIS-compatible music player
- Git (for cloning the repository)

Some features may require additional system support or dependencies.

---

## 2. Debian

Open a terminal and run:

```bash
sudo apt update
sudo apt install kitty python3 python3-numpy python3-pil playerctl pulseaudio-utils git
```

---

## 3. Arch Linux

```bash
sudo pacman -Syu
sudo pacman -S kitty python python-numpy python-pillow playerctl libpulse git
```

---

## 4. Fedora

```bash
sudo dnf install kitty python3 python3-numpy python3-pillow playerctl pulseaudio-utils git
```

---

## 5. Linux Mint

```bash
sudo apt update
sudo apt install kitty python3 python3-numpy python3-pil playerctl pulseaudio-utils git
```

---

## 6. openSUSE

```bash
sudo zypper refresh
sudo zypper install kitty python3 python3-numpy python3-Pillow playerctl pulseaudio-utils git
```

---

## 7. Manjaro

```bash
sudo pacman -Syu
sudo pacman -S kitty python python-numpy python-pillow playerctl libpulse git
```

---

## 8. EndeavourOS

```bash
sudo pacman -Syu
sudo pacman -S kitty python python-numpy python-pillow playerctl libpulse git
```

---

## 9. Downloading Artcava

Clone the repository:

```bash
git clone https://github.com/kbhankins2012-crypto/Artcava.git
```

Enter the project directory:

```bash
cd Artcava
```

Alternatively, download the repository as a ZIP file and extract it.

---

## 10. Making Artcava Executable

Run:

```bash
chmod +x Artcava.py
```

---

## 11. Launching Artcava

Launch Artcava inside Kitty:

```bash
kitty --hold python3 Artcava.py
```

Artcava should now launch.

---

## 12. Kitty Transparency Setup

Artcava supports terminal transparency through Kitty's background opacity setting.

### 1. Create the Kitty Configuration Directory

```bash
mkdir -p ~/.config/kitty
```

### 2. Open the Kitty Configuration File

```bash
nano ~/.config/kitty/kitty.conf
```

### 3. Enable Transparency

Add the following line:

```conf
background_opacity 0.85
```

You can adjust the value depending on how transparent you want your terminal:

| Opacity | Appearance |
|---|---|
| `1.0` | Fully opaque |
| `0.9` | Slightly transparent |
| `0.85` | Recommended starting point |
| `0.7` | More transparent |
| `0.5` | Very transparent |

### 4. Save Your Configuration

If you're using Nano:

1. Press `CTRL + O` to save.
2. Press `ENTER` to confirm.
3. Press `CTRL + X` to exit.

### 5. Restart or Reload Kitty

Close and reopen Kitty for the setting to take effect.

Alternatively, reload Kitty's configuration with:

```text
CTRL + SHIFT + F5
```

**Note:** Transparency depends on your desktop environment and compositor. Background blur requires separate compositor support.

---

## 13. Updating Artcava

If you installed Artcava using Git, open its directory and run:

```bash
git pull
```

This downloads the latest changes from the repository.

If you made local changes to the project, save or back them up before updating.

---

## 14. Creating an Application Menu Launcher

To launch Artcava from your desktop application menu, create a desktop entry:

```bash
mkdir -p ~/.local/share/applications
nano ~/.local/share/applications/artcava.desktop
```

Paste this:

```ini
[Desktop Entry]
Version=1.0
Type=Application
Name=Artcava
Comment=Terminal music visualization and playback experience
Exec=kitty --hold python3 /FULL/PATH/TO/Artcava/Artcava.py
Icon=audio-x-generic
Terminal=false
Categories=AudioVideo;Audio;
```

Replace `/FULL/PATH/TO/Artcava/Artcava.py` with the actual location of your Python file.

Save and exit. Artcava should now appear in your desktop application menu.

---

## 15. Troubleshooting

### Kitty is not installed

Make sure Kitty is installed using your distribution's package manager.

### Missing Python modules

Make sure NumPy and Pillow are installed.

### Album artwork is not appearing

Make sure:
- `playerctl` is installed.
- Your music player supports MPRIS.
- Your music player is currently playing something.

### Audio capture is not working

Make sure PulseAudio utilities are installed and that `parec` is available.

### Lyrics are not appearing

Make sure the currently playing song has matching synchronized lyrics available through LRCLIB.

### Decorations are not displaying

Make sure you are running Artcava inside Kitty and that Kitty graphics support is working.

### Transparency is not working

Make sure `background_opacity` is configured in `~/.config/kitty/kitty.conf` and that your desktop environment supports transparency.

---

## 
