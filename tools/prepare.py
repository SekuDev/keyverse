from pathlib import Path
import math, random, shutil, struct, sys, wave
from xml.etree import ElementTree as ET

root = Path(sys.argv[1])
repo = Path(__file__).resolve().parents[1]
main = root / "android/app/src/main"
shutil.copyfile(repo / "src/main.dart", root / "lib/main.dart")
shutil.copyfile(repo / "src/Keyverse.kt", main / "kotlin/com/sekudev/keyverse/MainActivity.kt")
ns = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ns)
a = lambda name: "{" + ns + "}" + name
path = main / "AndroidManifest.xml"
doc = ET.parse(path)
app = doc.getroot().find("application")
app.set(a("label"), "KEYVERSE")
app.set(a("allowBackup"), "false")
service = ET.SubElement(app, "service", {a("name"):".KeyverseIme",a("label"):"KEYVERSE",a("permission"):"android.permission.BIND_INPUT_METHOD",a("exported"):"true"})
intent = ET.SubElement(service,"intent-filter")
ET.SubElement(intent,"action",{a("name"):"android.view.InputMethod"})
ET.SubElement(service,"meta-data",{a("name"):"android.view.im",a("resource"):"@xml/keyverse_ime"})
doc.write(path, encoding="utf-8", xml_declaration=True)
xml = main / "res/xml"
xml.mkdir(parents=True,exist_ok=True)
(xml / "keyverse_ime.xml").write_text('<input-method xmlns:android="http://schemas.android.com/apk/res/android" android:settingsActivity="com.sekudev.keyverse.MainActivity"><subtype android:imeSubtypeLocale="en_US" android:imeSubtypeMode="keyboard" /></input-method>')
raw = main / "res/raw"
raw.mkdir(parents=True,exist_ok=True)
rng = random.Random(42)
rate = 44100
with wave.open(str(raw/"keyclick.wav"),"wb") as f:
    f.setparams((1,2,rate,0,"NONE","not compressed"))
    samples = []
    for i in range(int(rate*.075)):
        t = i/rate
        v = .42*math.sin(2*math.pi*220*t)*math.exp(-t*75) + .32*rng.uniform(-1,1)*math.exp(-t*260)
        samples.append(struct.pack("<h",int(max(-1,min(1,v))*30000)))
    f.writeframes(b"".join(samples))
