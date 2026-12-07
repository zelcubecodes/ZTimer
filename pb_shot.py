# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder)
# then run:  python3 tests/browser/pb_shot.py   -- paths such as /tmp are only used for screenshots.
from playwright.sync_api import sync_playwright
with sync_playwright() as p:
    b=p.chromium.launch()
    ctx=b.new_context(viewport={'width':390,'height':844}, has_touch=True, is_mobile=True)
    pg=ctx.new_page(); pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
    pg.evaluate("""() => { const sb = document.querySelector('#scrambleDiv').getBoundingClientRect().bottom;
      const d = document.createElement('div'); d.id='zcongrats'; d.className='show'; d.innerHTML='<b>New average best!</b><br><u>Ao5</u> 0.36'; d.style.top=(sb+10)+'px'; document.body.appendChild(d); }""")
    pg.wait_for_timeout(500)
    r = pg.evaluate("() => { const e=document.querySelector('#zcongrats').getBoundingClientRect(); return {w:Math.round(e.width), h:Math.round(e.height), top:Math.round(e.top)}; }")
    print(r)
    pg.screenshot(path='/tmp/pb.png', clip={'x':0,'y':0,'width':390,'height':420})
    b.close()
