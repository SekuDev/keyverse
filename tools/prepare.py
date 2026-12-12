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
ET.SubElement(doc.getroot(), "uses-permission", {a("name"):"android.permission.VIBRATE"})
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
rate = 44100
profiles = {
    "thock": (180, 65, .34, 270),
    "cream": (310, 95, .15, 360),
    "clack": (780, 125, .48, 165),
    "click": (1550, 160, .52, 310),
}
for j, (name, (freq, decay, noise, noise_decay)) in enumerate(profiles.items()):
    rng = random.Random(42+j)
    with wave.open(str(raw/(name+".wav")),"wb") as f:
        f.setparams((1,2,rate,0,"NONE","not compressed"))
        samples = []
        low = 0.0
        for i in range(int(rate*.085)):
            t = i/rate
            white = rng.uniform(-1,1)
            low = .75*low + .25*white
            transient = low if name in ("thock","cream") else white
            envelope = min(1.0, i/8)
            v = envelope*(.48*math.sin(2*math.pi*freq*t)*math.exp(-t*decay) + noise*transient*math.exp(-t*noise_decay))
            samples.append(struct.pack("<h",int(max(-1,min(1,v))*30000)))
        f.writeframes(b"".join(samples))
