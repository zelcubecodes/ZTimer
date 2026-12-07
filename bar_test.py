# Top bar overlap check: run against the site on port 8765 (the original comparison on 8766 is optional).
from playwright.sync_api import sync_playwright
import sys
exec(open(__file__.replace('bar_test.py','bar_js.py')).read())
def run(port, tag):
    with sync_playwright() as p:
        b=p.chromium.launch()
        for w in (360, 390, 768):
            ctx=b.new_context(viewport={'width':w,'height':800}, has_touch=(w<800), is_mobile=(w<800))
            pg=ctx.new_page(); pg.goto(f'http://localhost:{port}/index.html', wait_until='load'); pg.wait_for_timeout(2500)
            pg.evaluate("() => { document.querySelector('.za-scope').click(); }"); pg.wait_for_timeout(800)
            pg.evaluate("() => { document.querySelector('.za-cases').classList.add('on'); }")
            r = pg.evaluate(JS)
            # a visible button covering the title's text?
            title = pg.evaluate("() => { const t=document.querySelector('.za-name'); const r=t.getBoundingClientRect(); const els=[...document.querySelectorAll('#zactionbar .za-btn')].filter(e=>getComputedStyle(e).display!=='none').map(e=>e.getBoundingClientRect()); const sp=document.createRange(); sp.selectNodeContents(t); const tr=sp.getBoundingClientRect(); return {text:t.textContent, l:Math.round(tr.left), r:Math.round(tr.right), hit: els.some(b=>tr.left<b.right-1 && tr.right>b.left+1)}; }")
            print(tag, w, title, 'box-overlaps:', r.get('overlaps'))
            if w==390: pg.screenshot(path=f'/tmp/bar_{tag}.png', clip={'x':0,'y':0,'width':390,'height':90})
            ctx.close()
        b.close()
run(8766,'ORIGINAL'); run(8765,'NEW')
