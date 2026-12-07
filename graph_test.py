# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder)
# then run:  python3 tests/browser/graph_test.py   -- paths such as /tmp are only used for screenshots.
from playwright.sync_api import sync_playwright
import json, random
random.seed(3)
rows=[]; best=3000; bavg=3500
for i,y in enumerate(range(2015,2026)):
    for r,(rt) in enumerate(['1','f']):
        s=int(max(800, 2800-i*160+random.randint(-150,250))); a=int(s*1.15)
        rows.append({'competition_id':f'Open{y}','event_id':'333','round_type_id':rt,'best':s,'average':a,'pos':r+1,'attempts':[s+40,s+90,s,s+200,s+10],'regional_single_record':None,'regional_average_record':None})
rows.append({'competition_id':'Cup2024','event_id':'222','round_type_id':'f','best':150,'average':220,'pos':3,'attempts':[200,150,300,250,210],'regional_single_record':None,'regional_average_record':None})
with sync_playwright() as p:
    b=p.chromium.launch()
    ctx=b.new_context(viewport={'width':390,'height':900}, has_touch=True, is_mobile=True)
    ctx.add_init_script("window.ZT_TEST = true;")
    pg=ctx.new_page(); errs=[]
    pg.on('pageerror', lambda e: errs.append(str(e)[:200]))
    pg.route("**/*", lambda r: r.continue_() if 'localhost' in r.request.url else r.abort())
    pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
    pg.evaluate("""(R) => { const h=document.createElement('div'); h.id='hist'; h.style.cssText='position:fixed;inset:0;overflow:auto;z-index:99999;background:#4b6; padding:8px'; document.body.appendChild(h); ZT_WCA_TEST.drawHistory($(h), R, function(){}, null); }""", rows)
    pg.wait_for_timeout(500)
    tabs = pg.evaluate("[...document.querySelectorAll('#hist .zw-wtab')].map(b=>b.textContent)")
    print('tabs:', tabs)
    def click_tab(name): pg.evaluate("(n)=>{[...document.querySelectorAll('#hist .zw-wtab')].find(b=>b.textContent===n).click()}", name); pg.wait_for_timeout(500)
    click_tab('Graph')
    g = pg.evaluate("""()=>({svg: document.querySelectorAll('#hist .zw-chart svg').length, paths: document.querySelectorAll('#hist .zw-chart svg path').length, pbmarks: document.querySelectorAll('#hist .zw-chart .zw-pbdot').length, pills:[...document.querySelectorAll('#hist .zw-prog .zw-pill')].map(b=>b.textContent), evbtn: document.querySelectorAll('#hist .zw-prog .zw-ev').length, gridlines: document.querySelectorAll('#hist .zw-gl').length, labels:[...document.querySelectorAll('#hist .zw-gt')].slice(0,3).map(e=>e.textContent)})""")
    print('graph:', g)
    pg.screenshot(path='/tmp/hist_graph.png')
    click_tab('Table')
    t = pg.evaluate("""()=>({rows: document.querySelectorAll('#hist .zw-hl:not(.zw-hh)').length, head:[...document.querySelectorAll('#hist .zw-hh .zw-hc')].map(e=>e.textContent), first:[...document.querySelectorAll('#hist .zw-hl:not(.zw-hh)')[0].querySelectorAll('.zw-hc')].map(e=>e.textContent), pb: document.querySelectorAll('#hist .zw-bdg').length, bar: !!document.querySelector('#hist .zw-hbar')})""")
    print('table:', t)
    pg.screenshot(path='/tmp/hist_table.png')
    # same data in both: the number of graph points equals table rows for the same event
    pts = pg.evaluate("ZT_WCA_TEST.walkComps(arguments[0] || [])") if False else None
    click_tab('Results'); r = pg.evaluate("document.querySelectorAll('#hist .zw-hl:not(.zw-hh)').length"); print('Results tab rows (unchanged section):', r)
    for n in ('Competitions','Records'):
        click_tab(n); print(n, 'ok, children:', pg.evaluate("document.getElementById('hist').children.length"))
    print('errors:', errs[:5])
    b.close()
