# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder), then run: python3 tests/browser/trainer_height.py
from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,h in ((390,844),(1100,800),(390,520)):
        ctx=b.new_context(viewport={'width':w,'height':h}, has_touch=(w<800), is_mobile=(w<800)); pg=ctx.new_page()
        pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2000)
        pg.evaluate("() => { document.querySelector('.za-scope').click(); }"); pg.wait_for_timeout(500)
        pg.evaluate("() => { document.querySelector('.za-title').click(); }"); pg.wait_for_timeout(700)
        hs=[]
        for i in range(10):
            pg.evaluate("(i)=>document.querySelectorAll('.ztr-tab')[i].click()", i); pg.wait_for_timeout(120)
            r=pg.evaluate("()=>{const c=document.querySelector('.zapp-card').getBoundingClientRect(); const g=document.querySelector('.ztr-grid'); return [Math.round(c.height), Math.round(c.top), g.scrollHeight>g.clientHeight, document.querySelectorAll('.ztr-grid .zset').length]}")
            hs.append(r)
        heights=set(x[0] for x in hs); tops=set(x[1] for x in hs)
        print(w,h,'popup heights across the 10 tabs:',sorted(heights),'tops:',sorted(tops),'| sets per tab:',[x[3] for x in hs],'| scrolls:',[x[2] for x in hs].count(True),'tabs')
        if w==390 and h==844: pg.screenshot(path='/tmp/trainer_h_phone.png')
        ctx.close()
    b.close()
