"""Generate small local audio test files. FFmpeg is a CI tool, not a runtime dependency."""
from pathlib import Path
import struct
import subprocess
import sys

folder=Path(sys.argv[1])
folder.mkdir(parents=True,exist_ok=True)
def encode(name,*args):
    subprocess.run(["ffmpeg","-hide_banner","-loglevel","error","-y","-f","lavfi","-i","sine=frequency=440:sample_rate=48000:duration=3",*args,str(folder/name)],check=True)

for name,args in [
    ("pcm.wav",["-c:a","pcm_s16le"]),
    ("hires.wav",["-ar","96000","-c:a","pcm_s24le","-ac","2"]),
    ("float.wav",["-c:a","pcm_f32le"]),
    ("music.mp3",["-c:a","libmp3lame"]),
    ("music.mp2",["-c:a","mp2"]),
    ("music.flac",["-c:a","flac"]),
    ("voice.m4a",["-c:a","aac"]),
    ("voice.aac",["-c:a","aac","-f","adts"]),
    ("ringtone.m4r",["-c:a","aac","-f","ipod"]),
    ("apple-lossless.m4a",["-c:a","alac"]),
    ("apple-lossless.alac",["-c:a","alac","-f","ipod"]),
    ("apple.aiff",["-c:a","pcm_s24be"]),
    ("apple.aif",["-c:a","pcm_s16be","-f","aiff"]),
    ("voice.caf",["-c:a","pcm_s16le"]),
    ("old.wma",["-c:a","wmav2"]),
    ("lossless.wv",["-c:a","wavpack"]),
    ("lossless.tta",["-c:a","tta"]),
    ("voice.ogg",["-c:a","libvorbis"]),
    ("voice.opus",["-c:a","libopus"]),
    ("voice.3gp",["-c:a","aac","-f","3gp"]),
    ("audio.mov",["-c:a","aac"]),
    ("audio.mp4",["-c:a","aac"]),
    ("audio.mka",["-c:a","flac"]),
    ("surround.ac3",["-ac","6","-c:a","ac3","-b:a","448k"]),
    ("surround.eac3",["-ac","6","-c:a","eac3","-b:a","448k"]),
    ("surround.dts",["-ac","6","-c:a","dca","-strict","-2","-b:a","768k"]),
    ("legacy.au",["-c:a","pcm_mulaw"]),
]:
    encode(name,*args)

# DSD64 stereo, a balanced repeating bit pattern, not a recording.
rate=2822400
block=4096
n=rate*3//8
pad=((n+block-1)//block)*block
dsd=bytes([0x69])*(pad*2)
fmt=b"fmt "+struct.pack("<QIIIIIIQII",52,1,0,2,2,rate,1,n*8,block,0)
data=b"data"+struct.pack("<Q",12+len(dsd))+dsd
(folder/"dsd64.dsf").write_bytes(b"DSD "+struct.pack("<QQQ",28,28+len(fmt)+len(data),0)+fmt+data)
def chunk(tag,data):
    return tag+struct.pack(">Q",len(data))+data+(b"\0" if len(data)%2 else b"")
prop=b"SND "+chunk(b"FS  ",struct.pack(">I",rate))+chunk(b"CHNL",struct.pack(">H",2)+b"SLFTSRGT")+chunk(b"CMPR",b"DSD "+bytes([14])+b"not compressed")
body=b"DSD "+chunk(b"FVER",struct.pack(">I",0x01050000))+chunk(b"PROP",prop)+chunk(b"DSD ",bytes([0x69])*(n*2))
(folder/"dsd64.dff").write_bytes(chunk(b"FRM8",body))

# A standard AMR-NB no-data frame; avoid needing a separate AMR encoder.
(folder/"voice.amr").write_bytes(b"#!AMR\n"+bytes([0x7c])*150)
