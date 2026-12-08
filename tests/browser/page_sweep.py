# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder), then run: python3 tests/browser/page_sweep.py
from playwright.sync_api import sync_playwright
import json
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,h,mob in ((390,844,True),(1100,800,False)):
        ctx=b.new_context(viewport={'width':w,'height':h}, has_touch=mob, is_mobile=mob); pg=ctx.new_page(); errs=[]
        pg.on('pageerror', lambda e: errs.append('PAGEERROR '+str(e)[:200]))
        pg.on('console', lambda m: errs.append('console.error '+m.text[:150]) if m.type=='error' and 'ERR_NAME_NOT_RESOLVED' not in m.text and 'Failed to load resource' not in m.text else None)
        pg.route("**/*", lambda r: r.continue_() if 'localhost' in r.request.url else r.abort())
        pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
        bar = pg.evaluate("[...document.querySelectorAll('#zbar > *, .zbar > *, #zbottom > *')].map(e=>e.className+'|'+(e.getAttribute('aria-label')||e.textContent||'').slice(0,20))")
        n = pg.evaluate("document.querySelectorAll('#zbar > *').length")
        print(w, 'bottom bar items:', n)
        for i in range(n):
            pg.evaluate("(i)=>document.querySelectorAll('#zbar > *')[i].click()", i); pg.wait_for_timeout(900)
        # category dialog, sync page, trainer dialog, drawer
        pg.evaluate("document.querySelectorAll('#zbar > *')[0].click()"); pg.wait_for_timeout(400)
        for sel in ('.za-cat','.za-catbtn','.za-title'):
            pg.evaluate("(s)=>{const e=document.querySelector(s); if(e) e.click();}", sel); pg.wait_for_timeout(500)
            pg.evaluate("document.querySelectorAll('.zmodal, .zapp').forEach(e=>e.remove())")
        print(w, 'errors:', errs[:6] if errs else 'none')
        ctx.close()
    b.close()
