from pathlib import Path
import json,re,sys

root=Path(sys.argv[1])
app=root/'src/legacy/app.js'
s=app.read_text()
a='<div class="toolbar"><button class="secondary" data-pwa-install>'
assert s.count(a)==1
i=s.index(a); j=s.index('</div><p data-pwa-status',i)
s=s[:i]+"<div class=\"pwa-actions\"><div class=\"pwa-action-row\"><button class=\"secondary\" data-pwa-install aria-label=\"Установить приложение\">${I('install')} Установить</button><button class=\"secondary\" data-share-app aria-label=\"Поделиться приложением\">${I('share')} Поделиться</button></div><div class=\"pwa-action-row\"><button class=\"secondary\" data-pwa-check aria-label=\"Проверить обновления\">${I('refresh')} Проверить</button><button class=\"primary\" data-pwa-apply aria-label=\"Применить обновление\" hidden>Обновить</button></div>"+s[j:]
icons={
 'settings':'<path d="M12 8a4 4 0 1 1 0 8 4 4 0 0 1 0-8z"/><path d="m9 3-.8 2.4-2.1 1.2-2.5-.5-2 3.5 1.7 1.9v2L1.6 15.4l2 3.5 2.5-.5 2.1 1.2L9 22h4l.8-2.4 2.1-1.2 2.5.5 2-3.5-1.7-1.9v-2l1.7-1.9-2-3.5-2.5.5-2.1-1.2L13 3z" transform="translate(1 -.5)"/>',
 'gamepad':'<path d="M6.7 6h10.6a3 3 0 0 1 2.96 2.5l1.21 7.19a2 2 0 0 1-3.35 1.77L15 14H9l-3.12 3.46a2 2 0 0 1-3.35-1.77l1.21-7.19A3 3 0 0 1 6.7 6Z"/><path d="M8 9v4m-2-2h4m5 0h.01m3 1h.01"/>'
}
assert s.count('const I=EurekaRuntime.icon;')==1
s=s.replace('const I=EurekaRuntime.icon;', 'const layoutIcons='+json.dumps(icons,ensure_ascii=False)+';\n'+
 r"""const I=name=>Object.hasOwn(layoutIcons,name)?'<svg class="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">'+layoutIcons[name]+'</svg>':EurekaRuntime.icon(name);""")
assert s.count("['games','Игры','puzzle']")==1
s=s.replace("['games','Игры','puzzle']","['games','Игры','gamepad']")
app.write_text(s)
css=root/'style.css'
css.write_text(css.read_text()+'\n'+".pwa-actions{display:grid;gap:8px;margin-block:8px}\n.pwa-action-row{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:8px}\n.pwa-action-row>button{display:flex;align-items:center;justify-content:center;gap:6px;min-width:0;min-height:44px;padding-inline:5px;text-align:center;white-space:normal;overflow-wrap:anywhere}\n.pwa-action-row>button>svg{flex:none}\n.pwa-action-row>button[hidden]{display:none}\n")
for name in ['package.json','package-lock.json','index.html']:
 p=root/name
 s=p.read_text()
 p.write_text(s.replace('3.2.8','3.2.9'))
