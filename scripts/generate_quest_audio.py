"""Deterministic original SPUDZWARE ambient studies and UI tones. No sampled or Minecraft audio."""
from pathlib import Path
import numpy as np
import wave

RATE=22050
OUT=Path(__file__).resolve().parents[1]/'native/quest/src/main/assets/audio'
OUT.mkdir(parents=True,exist_ok=True)

def write(name,data):
    # Conservative mastering, bounded PCM, and silent endpoints avoid clicks.
    data=np.tanh(data)
    peak=float(np.max(np.abs(data)))
    if peak>0:data=data/peak*.28
    pcm=(data*32767).astype('<i2')
    with wave.open(str(OUT/name),'wb') as wav:
        wav.setnchannels(1);wav.setsampwidth(2);wav.setframerate(RATE);wav.writeframes(pcm.tobytes())

def tone(midi,duration,bell=False):
    t=np.arange(int(duration*RATE))/RATE;f=440*2**((midi-69)/12)
    attack=1-np.exp(-t/(.04 if bell else .85))
    envelope=attack*np.exp(-t/(2.7 if bell else 5.2))
    harmonics=np.sin(2*np.pi*f*t)+.19*np.sin(2*np.pi*f*2*t+.15)+.035*np.sin(2*np.pi*f*3*t)
    tail=np.minimum(1,np.maximum(0,(duration-t)/.6))
    return envelope*harmonics*tail

for number,name in enumerate(['violet_valley.wav','quiet_horizon.wav']):
    length=78+number*6;audio=np.zeros(length*RATE)
    chords=([[50,57,60,64],[46,53,57,60],[48,55,58,62],[53,60,64,67]] if number==0 else [[48,55,60,64],[45,52,57,60],[53,60,65,69],[50,57,62,65]])
    melody=([74,69,72,76,67,70,74,69,65,72,69,62] if number==0 else [72,76,67,69,65,72,74,67,64,69,72,60])
    def add(start,value,scale):
        at=int(start*RATE);n=min(len(value),len(audio)-at)
        if n>0:audio[at:at+n]+=value[:n]*scale
    for bar in range(8):
        for voice,note in enumerate(chords[bar%4]):add(1+bar*9+voice*.24,tone(note,11),.026)
    for i,note in enumerate(melody):add(5+i*5.4,tone(note,9,True),.035)
    dry=audio.copy()
    for delay,level in [(0.31,.13),(.67,.10),(1.17,.07),(1.81,.045)]:
        offset=int(delay*RATE);audio[offset:]+=dry[:-offset]*level
    t=np.arange(len(audio))/RATE;audio*=np.minimum(1,t/4)*np.minimum(1,(length-t)/4)
    write(name,audio)
for name,notes,duration in [('hover',[76],.075),('select',[69,76],.15),('back',[64],.12),('success',[67,72,76],.28),('error',[57,55],.22)]:
    t=np.arange(int(duration*RATE))/RATE;audio=np.zeros(len(t))
    for note in notes:
        f=440*2**((note-69)/12);audio+=np.sin(2*np.pi*f*t)*np.sin(np.pi*t/duration)**2*.025/len(notes)
    # UI assets are quieter than music mastering.
    write('ui_'+name+'.wav',audio);p=OUT/('ui_'+name+'.wav')
    with wave.open(str(p),'rb') as wav:frames=np.frombuffer(wav.readframes(wav.getnframes()),dtype='<i2').astype(float)*.28
    with wave.open(str(p),'wb') as wav:wav.setnchannels(1);wav.setsampwidth(2);wav.setframerate(RATE);wav.writeframes(frames.astype('<i2').tobytes())
print('Created two original ambient studies and five original UI tones.')
