# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder)
# then run:  python3 tests/browser/cust_test.py   -- paths such as /tmp are only used for screenshots.
from playwright.sync_api import sync_playwright
BUILD = """() => {
  const host = document.createElement('div'); host.id='ch'; host.className='zp-body'; host.style.cssText='position:fixed;inset:0;overflow:auto;z-index:99999;background:#d8e;padding:8px';
  const pp = document.createElement('div'); pp.className='zw-pp editing';
  [['L','zw-pleft','Left column',3],['M','zw-pmid','Middle column',2],['R','zw-pright','Wide column',3]].forEach(([c,cls,nm,n])=>{
    const col=document.createElement('div'); col.className=cls+' zw-col'; col.setAttribute('data-col',c);
    col.innerHTML='<div class="zw-colname">'+nm+'</div>'+Array.from({length:n},(_,i)=>'<div class="zw-slot edit" style="height:90px;margin:6px 0;background:#fff;border-radius:12px">card '+c+i+'</div>').join('');
    pp.appendChild(col); });
  const tray=document.createElement('div'); tray.className='zw-tray zw-col'; tray.setAttribute('data-col','H'); tray.innerHTML='<div class="zw-colname">Hidden cards</div>';
  host.appendChild(pp); host.appendChild(tray); document.body.appendChild(host); }"""
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,mobile in ((390,True),(720,True),(820,True),(1024,False),(1366,False)):
        ctx=b.new_context(viewport={'width':w,'height':800}, has_touch=mobile, is_mobile=mobile)
        pg=ctx.new_page(); pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(1500)
        pg.evaluate(BUILD); pg.wait_for_timeout(300)
        r=pg.evaluate("""() => [...document.querySelectorAll('#ch .zw-pp > .zw-col')].map(c=>{const r=c.getBoundingClientRect(); return [Math.round(r.left),Math.round(r.top),Math.round(r.width)]})""")
        sbs = len(set(x[1] for x in r))==1
        print(w, 'columns (left,top,width):', r, '-> side by side' if sbs else '-> stacked')
        if w==820: pg.screenshot(path='/tmp/cust_820.png')
        ctx.close()
    b.close()
