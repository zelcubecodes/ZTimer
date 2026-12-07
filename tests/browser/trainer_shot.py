# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder)
# then run:  python3 tests/browser/trainer_shot.py   -- paths such as /tmp are only used for screenshots.
from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,h,tag in ((390,844,'phone'),(1100,800,'desktop')):
        ctx=b.new_context(viewport={'width':w,'height':h}, has_touch=(w<800), is_mobile=(w<800))
        pg=ctx.new_page(); pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
        pg.evaluate("() => { document.querySelector('.za-scope').click(); }"); pg.wait_for_timeout(600)
        pg.evaluate("() => { document.querySelector('.za-title').click(); }"); pg.wait_for_timeout(900)
        info = pg.evaluate("""() => { const tabs=[...document.querySelectorAll('.ztr-tab')]; const rows=new Set(tabs.map(t=>Math.round(t.getBoundingClientRect().top))); const names=[...document.querySelectorAll('.ztr-grid .zset b')].map(e=>e.textContent); const labs=[...document.querySelectorAll('.ztr-grid .zpl')].map(e=>e.textContent);
          const sc=document.querySelector('.ztr-tabs'); return {tabs:tabs.map(t=>t.textContent), rows:rows.size, scrolls: sc.scrollWidth>sc.clientWidth, names:names.slice(0,8), labs:labs.slice(0,8)}; }""")
        print(tag, info)
        pg.screenshot(path=f'/tmp/trainer_{tag}.png')
        if tag=='phone':
            pg.evaluate("() => { const sc=document.querySelector('.ztr-tabs'); sc.scrollLeft=9999; }"); pg.wait_for_timeout(300)
            pg.screenshot(path='/tmp/trainer_phone_scrolled.png', clip={'x':0,'y':0,'width':390,'height':420})
        ctx.close()
    b.close()
