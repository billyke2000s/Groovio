# Fetch the exact public OFL font used by the original Android UI.
import hashlib, pathlib, urllib.request, io
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
base="https://raw.githubusercontent.com/google/fonts/main/ofl/figtree/"
out=pathlib.Path(__file__).parent/"build"/"native-fonts"/"fonts"
out.mkdir(parents=True,exist_ok=True)
def fetch(name,expected):
    with urllib.request.urlopen(base+name,timeout=30) as response:
        data=response.read(2_000_000)
    actual=hashlib.sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()
    if actual!=expected: raise RuntimeError("Pinned Figtree resource changed: "+name)
    return data
data=fetch("Figtree%5Bwght%5D.ttf","579e2ab5f30beb21cd0b618dd0796b0fce0eff8e")
(out/"OFL.txt").write_bytes(fetch("OFL.txt","80b12bb3d0c0942676657ef6d125daf4a1e1346d"))
for weight in (400,500,600,700,900):
    instantiateVariableFont(TTFont(io.BytesIO(data)),{"wght":weight},inplace=True).save(out/f"Figtree-{weight}.ttf")
