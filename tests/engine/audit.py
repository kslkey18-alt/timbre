#!/usr/bin/env python3
"""Measure every preset on Android's own effect code. See README, 开发与验证.

usage: audit.py BENCH CLASSES CLIP.f32...   (48 kHz stereo float32, at least 11 s)

Every clip is also pushed to a loud modern master, because that is where 2.0 failed.
Columns: overall loudness, voice band 300-3400 Hz, punch (how far 10 ms peaks stand
out), each against the untouched clip, and the error if overs were clipped hard.
"""
import os, subprocess, sys, tempfile, warnings
from concurrent.futures import ThreadPoolExecutor
import numpy as np, pyloudnorm
from scipy import signal
from scipy.ndimage import minimum_filter1d

warnings.filterwarnings('ignore')
FS, CENTERS = 48000, [31, 63, 125, 250, 500, 1000, 2000, 4000, 8000, 16000]
meter = pyloudnorm.Meter(FS)
lufs = meter.integrated_loudness
MODES = [('Galaxy Buds4 Pro (Bluetooth, full scale into the engine)', 'buds', 0, 24, 100),
         ('other Bluetooth earphones at full volume', 'plain', 0, 0, 100),
         ('wired earphones, volume 24 dB down', 'plain', 24, 24, 100),
         ('Galaxy S26 Ultra speaker, volume 18 dB down', 'speaker', 18, 18, 100),
         ('Galaxy S26 Ultra speaker, full volume', 'speaker', 0, 0, 100),
         ('Galaxy Buds4 Pro, strength 150', 'buds', 0, 24, 150)]
# What the S26 Ultra speaker plays, dB against its median (Notebookcheck, full volume).
SPEAKER = ([20, 63, 100, 125, 160, 200, 250, 315, 400, 500, 630, 800, 1000, 1250, 1600, 2000, 2500, 3150, 4000, 5000, 6300, 8000, 10000, 12500, 16000, 24000],
           [-60, -45, -32.9, -28.5, -21.5, -19.3, -17.4, -16.4, -15.6, -7.7, -3.3, 0, -1.2, 2.3, 3.9, 5.7, 5.3, 3.2, 4.9, 5, 2.7, 1.4, 1.3, -9.1, -15.6, -40])

def heard(x, device):
    """The signal as the device plays it, so that loudness is judged where it leaves the speaker."""
    if device != 'speaker': return x
    n = len(x); f = np.fft.rfftfreq(n, 1 / FS)
    h = 10 ** (np.interp(np.log(np.maximum(f, 20)), np.log(SPEAKER[0]), SPEAKER[1]) / 20)
    return np.fft.irfft(np.fft.rfft(x, axis=0) * h[:, None], n, axis=0)

def load(path): return np.fromfile(path, np.float32).reshape(-1, 2).astype(float)

def master(x, target):
    """A look-ahead limiter driven until the clip is as loud as a modern release."""
    g = target - lufs(x)
    w = np.hanning(481)
    for _ in range(6):
        y = x * 10 ** (g / 20)
        need = np.minimum(1, .97 / np.maximum(np.abs(y).max(1), 1e-9))
        z = np.clip(y * np.convolve(minimum_filter1d(need, 481), w / w.sum(), 'same')[:, None], -.98, .98)
        g += target - lufs(z)
    return z

def octaves(x, centers=CENTERS, width=1.):
    f, p = signal.welch(x, FS, nperseg=8192, axis=0)
    p = p.sum(1)
    return np.array([10 * np.log10(p[(f >= c * 2 ** (-width / 2)) & (f < c * 2 ** (width / 2))].sum() + 1e-20) for c in centers])

def punch(x):
    m = len(x) // 480
    e = (x[:m * 480] ** 2).reshape(m, 480, 2).mean((1, 2)) + 1e-12
    d = 10 * np.log10(e / np.convolve(e, np.ones(40) / 40, 'same'))
    return np.percentile(d[10 * np.log10(e) > -60], 97)

def side(x):    # side against middle, 6 to 14 kHz
    f, m = signal.welch(x.sum(1), FS, nperseg=4096)
    _, s = signal.welch(x[:, 0] - x[:, 1], FS, nperseg=4096)
    k = (f > 6000) & (f < 14000)
    return 10 * np.log10(s[k].sum() / m[k].sum())

def lag(x, y):
    n = min(len(x), len(y), FS * 6)
    return int(np.argmax(np.abs(signal.correlate(y[:n].sum(1), x[:n].sum(1), 'full', method='fft'))) - (n - 1))

def main():
    bench, classes, paths = sys.argv[1], sys.argv[2], sys.argv[3:]
    clips = {}
    for p in paths:
        n, x = os.path.splitext(os.path.basename(p))[0], load(p)
        clips[n] = x
        clips[n + '!'] = master(x, -8.5)
    env = {k: v for k, v in os.environ.items() if k != 'JAVA_TOOL_OPTIONS'}
    env['LC_ALL'] = 'C.UTF-8'
    java = lambda *a: subprocess.run(['java', '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-cp', classes, 'dev.timbre.sound.PlanDump', *map(str, a)],
                                     check=True, stdout=subprocess.PIPE, env=env).stdout.decode()
    with tempfile.TemporaryDirectory() as tmp:
        def engine(cfg, x):
            fd, a = tempfile.mkstemp(dir=tmp); os.close(fd)
            x.astype(np.float32).tofile(a)
            subprocess.run([bench, cfg, a, a + 'o', str(FS)], check=True, stderr=subprocess.DEVNULL)
            y = load(a + 'o'); os.remove(a); os.remove(a + 'o')
            return y
        def job(cfg, clip, volume, device):
            x = clips[clip]; a = 10 ** (-volume / 20)
            y = engine(cfg, x * a); y = y[lag(x, y):]; x = x[:len(y)]
            e = y - np.clip(y, -1, 1)
            clipped = 10 * np.log10((e ** 2).sum() / (y ** 2).sum() + 1e-12)
            y = y / a
            u, v = heard(x, device), heard(y, device)
            voice = lambda z: octaves(z, [1010], 3.5)[0]
            return np.r_[lufs(v) - lufs(u), voice(v) - voice(u), punch(v) - punch(u), clipped, side(y) - side(x), octaves(y) - octaves(x)]
        for title, device, room, quiet, strength in MODES:
            names = [l.split() for l in java(tmp, strength, device, room, quiet).splitlines()]
            print(title)
            shapes = []
            for i, name, *_ in names:
                with ThreadPoolExecutor(4) as pool:
                    r = np.array(list(pool.map(lambda c: job('%s/%s.cfg' % (tmp, i), c, room, device), clips)))
                shapes.append(r[:, 5:].mean(0))
                print('  %-4s loudness %+.1f..%+.1f  voice %+.1f..%+.1f  punch %+.1f..%+.1f  clip error %.0f dB  side %+.1f | ' % (name, *[f(r[:, k]) for k in range(3) for f in (min, max)], max(r[:, 3]), r[:, 4].mean())
                      + ' '.join('%+.1f' % v for v in shapes[-1]))
            gaps = np.array([[np.abs(d).max(), np.abs(d).mean()] for i, a in enumerate(shapes) for b in shapes[i + 1:] for d in [a - b - (a - b).mean()]])
            print('  between presets: average gap %.1f dB, widest octave of the closest pair %.1f dB' % (gaps[:, 1].mean(), gaps[:, 0].min()))

        # A voice in the middle of the mix has to stay there, and attacks have to stay sharp.
        java(tmp, 100, 'buds', 0, 0)
        mono = clips[os.path.splitext(os.path.basename(paths[0]))[0]].mean(1)
        centre = np.stack([mono, mono], 1)
        t, q = np.zeros((FS * 2, 2)), np.arange(2400) / FS
        for f in (300, 2500, 9000): t[FS:FS + 2400] += (np.sin(2 * np.pi * f * q) * np.exp(-q * 300))[:, None] * .2
        print('left/right error of a centred voice, 300-6000 Hz and above, and echo before an attack')
        for i, name, *_ in names:
            y = engine('%s/%s.cfg' % (tmp, i), centre)
            w = []
            for lo, hi in ((300, 6000), (6000, 15000)):
                f = lo; worst = 0
                while f < hi:
                    sos = signal.butter(2, [f / 1.08, f * 1.08], 'bandpass', fs=FS, output='sos')
                    z = signal.sosfilt(sos, y[FS:FS * 8], axis=0); worst = max(worst, abs(10 * np.log10((z[:, 0] ** 2).sum() / (z[:, 1] ** 2).sum()))); f *= 1.15
                w.append(worst)
            p = engine('%s/%s.cfg' % (tmp, i), t); s = FS + 960; z = p[:, 0]
            print('  %-4s %.1f dB  %.1f dB  %.0f dB' % (name, *w, 10 * np.log10((z[s - 960:s - 24] ** 2).sum() / (z[s:s + 240] ** 2).sum())))

main()
