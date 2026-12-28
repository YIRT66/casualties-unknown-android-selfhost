from pathlib import Path
import base64,hashlib
root=Path(__file__).resolve().parent.parent/'companion'
src=root/'assets/studio'
def read(name):return (src/name).read_text(encoding='utf8')
html=read('index.html')
js=read('app.js')
css=read('style.css')
assert '</script' not in js.lower() and '</style' not in css.lower()
digest=base64.b64encode(hashlib.sha256(js.encode()).digest()).decode()
html=html.replace("script-src 'self'",f"script-src 'sha256-{digest}'")
html=html.replace('<link rel="stylesheet" href="./style.css"><link rel="icon" href="./mark.svg">','<style>'+css+'</style>')
html=html.replace('<script src="./app.js" defer></script>','<script>'+js+'</script>')
assert js in html and css in html and '<script src=' not in html and '<link rel=' not in html
(root/'res/raw/studio_page.html').write_bytes(html.encode())
