"""Empaqueta proto.html como contenido local del APK: sin red, sin estado inicial.

La app empieza sin meta (abre el asistente). Las actualizaciones conservan el
estado privado guardado por la app en el teléfono.
"""
from pathlib import Path
import re
import shutil

HERE = Path(__file__).resolve().parent
PROHIBIDO = ('fetch(', 'XMLHttpRequest', 'WebSocket', 'EventSource', 'sendBeacon', 'importScripts',
             'serviceWorker', 'yourwebcrafter', 'http://', 'https://')


def build():
    src = (HERE / 'proto.html').read_text(encoding='utf-8')
    gradle = (HERE / 'android/app/build.gradle.kts').read_text(encoding='utf-8')
    version = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)[1]
    if src.count("'__VERSION__'") != 1:
        raise RuntimeError('proto.html debe declarar VERSION = \'__VERSION__\' una sola vez')
    doc = src.replace("'__VERSION__'", "'" + version + "'")
    if "connect-src 'none'" not in doc or "default-src 'none'" not in doc:
        raise RuntimeError('Falta la política de contenido sin red')
    # El SVG usa el espacio de nombres w3.org solo como identificador; no es una petición.
    revisar = doc.replace('http://www.w3.org/2000/svg', '')
    for forbidden in PROHIBIDO:
        if forbidden in revisar:
            raise RuntimeError('Dependencia remota en APK: ' + forbidden)
    out = HERE / 'android/app/src/main/assets'
    out.mkdir(parents=True, exist_ok=True)
    (out / 'index.html').write_text(doc, encoding='utf-8', newline='\n')
    icons = HERE / 'android/app/src/main/res/drawable'
    icons.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(HERE / 'assets/icono-192.png', icons / 'ic_launcher.png')
    print('Proto ' + version + ': contenido local generado, sin red y sin datos iniciales.')


if __name__ == '__main__':
    build()
