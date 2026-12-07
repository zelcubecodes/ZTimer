# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder)
# then run:  python3 tests/browser/hs_test.py   -- paths such as /tmp are only used for screenshots.
from playwright.sync_api import sync_playwright
BUILD = """() => {
  const host = document.createElement('div'); host.id='tp'; host.style.cssText='position:fixed;left:0;top:0;width:100%;height:600px;overflow-y:auto;z-index:99999;background:#fff';
  const card = document.createElement('div'); card.className='zw-card zw-htab';
  const sc = document.createElement('div'); sc.className='zw-hscroll'; const t = document.createElement('div'); t.className='zw-ht';
  for (let i=0;i<60;i++){ const r=document.createElement('div'); r.className='zw-hl'; r.style.height='40px'; r.innerHTML='<span class="zw-hc zw-hcomp">Comp '+i+'</span><span class="zw-hc zw-hround">Final</span><span class="zw-hc zw-hsolves">1.23 2.34 3.45 4.56 5.67</span><span class="zw-hc" style="width:300px">more</span>'; t.appendChild(r); }
  sc.appendChild(t); card.appendChild(sc); host.appendChild(card); document.body.appendChild(host); }"""
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,mobile in ((700,False),):
        ctx=b.new_context(viewport={'width':w,'height':800}, has_touch=mobile, is_mobile=mobile)
        pg=ctx.new_page(); pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2000)
        pg.evaluate(BUILD); pg.wait_for_timeout(600)
        pg.evaluate("document.getElementById('tp').scrollTop = 900"); pg.wait_for_timeout(200)
        r = pg.evaluate("""() => { const bar=document.querySelector('#tp .zw-hbar'), host=document.getElementById('tp'), sc=document.querySelector('#tp .zw-hscroll');
          if(!bar) return {err:'no bar'}; const br=bar.getBoundingClientRect(), hr=host.getBoundingClientRect();
          return {on: bar.classList.contains('on'), barBottomGap: Math.round(hr.bottom - br.bottom), barVisible: br.top>=hr.top && br.bottom<=hr.bottom+1, over: sc.scrollWidth>sc.clientWidth, barW: bar.scrollWidth, scW: sc.scrollWidth}; }""")
        print(w, 'bar:', r)
        # bar -> table
        pg.evaluate("document.querySelector('#tp .zw-hbar').scrollLeft = 120"); pg.wait_for_timeout(200)
        a = pg.evaluate("document.querySelector('#tp .zw-hscroll').scrollLeft")
        # table -> bar
        pg.evaluate("document.querySelector('#tp .zw-hscroll').scrollLeft = 60"); pg.wait_for_timeout(200)
        c = pg.evaluate("document.querySelector('#tp .zw-hbar').scrollLeft")
        print(w, 'sync bar->table', a, ' table->bar', c)
        if not mobile:
            # mouse drag on the table body, in the middle of a long table (far from its bottom)
            box = pg.evaluate("(()=>{const r=document.querySelector('#tp .zw-hscroll').getBoundingClientRect(); return {x:r.left+300,y:300}})()")
            pg.evaluate("document.querySelector('#tp .zw-hscroll').scrollLeft = 0"); pg.wait_for_timeout(100)
            pg.mouse.move(box['x'], box['y']); pg.mouse.down(); pg.mouse.move(box['x']-80, box['y'], steps=6); pg.mouse.up(); pg.wait_for_timeout(150)
            print(w, 'after mouse drag of 80px, table scrollLeft =', pg.evaluate("document.querySelector('#tp .zw-hscroll').scrollLeft"))
            # vertical wheel still scrolls the page container (no scroll trap)
            pg.evaluate("document.getElementById('tp').scrollTop = 0"); pg.mouse.move(box['x'], box['y']); pg.mouse.wheel(0, 300); pg.wait_for_timeout(300)
            print(w, 'vertical wheel moved the page by', pg.evaluate("document.getElementById('tp').scrollTop"))
        pg.screenshot(path=f'/tmp/hs_{w}.png', clip={'x':0,'y':0,'width':w,'height':600})
        ctx.close()
    b.close()
