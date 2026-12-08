# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder), then run: python3 tests/browser/customize_layout.py
from playwright.sync_api import sync_playwright
import json, random, re
random.seed(5)
rows=[]
for i,y in enumerate(range(2015,2026)):
    for rt in ('1','f'):
        s=int(max(800, 2800-i*160+random.randint(-150,250))); rows.append({'id':len(rows)+1,'competition_id':f'Open{y}','event_id':'333','round_type_id':rt,'pos':1,'best':s,'average':int(s*1.15),'format_id':'a','attempts':[s+40,s+90,s,s+200,s+10],'regional_single_record':None,'regional_average_record':None,'wca_id':'2012TEST01','name':'Test Person'})
person={'person':{'id':'2012TEST01','wca_id':'2012TEST01','name':'Test Person','url':'x','gender':'m','country_iso2':'US','delegate_status':None,'teams':[],'avatar':{'url':'','thumb_url':'','is_default':True}},'competition_count':11,
 'personal_records':{'333':{'single':{'best':800,'world_rank':100,'continent_rank':50,'country_rank':20},'average':{'best':1000,'world_rank':120,'continent_rank':60,'country_rank':25}}},'medals':{'gold':3,'silver':1,'bronze':0,'total':4},'records':{'national':0,'continental':0,'world':0,'total':0}}
def handler(route):
    u=route.request.url
    if 'localhost' in u: return route.continue_()
    if re.search(r'/persons/2012TEST01/results',u): return route.fulfill(status=200,content_type='application/json',body=json.dumps(rows))
    if re.search(r'/persons/2012TEST01/competitions',u): return route.fulfill(status=200,content_type='application/json',body='[]')
    if re.search(r'/persons/2012TEST01',u): return route.fulfill(status=200,content_type='application/json',body=json.dumps(person))
    if '/competitions/' in u: return route.fulfill(status=200,content_type='application/json',body='{}')
    return route.fulfill(status=404,content_type='application/json',body='{}')
with sync_playwright() as p:
    b=p.chromium.launch()
    for w,mobile in ((820,True),(1200,False)):
        ctx=b.new_context(viewport={'width':w,'height':1000}, has_touch=mobile, is_mobile=mobile)
        pg=ctx.new_page(); errs=[]
        pg.on('pageerror', lambda e: errs.append(str(e)[:160]))
        pg.route("**/*", handler)
        pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
        pg.evaluate("document.querySelectorAll('#zbar > *')[4].click()"); pg.wait_for_timeout(1000)
        inp = pg.locator("input[type=text]:visible, input[type=search]:visible, input:not([type]):visible").first
        inp.fill('2012TEST01'); inp.press('Enter'); pg.wait_for_timeout(2500)
        pg.evaluate("[...document.querySelectorAll('button')].find(b=>/customi/i.test(b.textContent)).click()"); pg.wait_for_timeout(800)
        cols = pg.evaluate("[...document.querySelectorAll('.zw-pp.editing > .zw-col')].map(c=>{const r=c.getBoundingClientRect(); return [c.className.replace('zw-col','').trim().slice(0,12), Math.round(r.left), Math.round(r.top), Math.round(r.width)]})")
        print(w,'editing columns:',cols, '-> side by side' if len(set(c[2] for c in cols))==1 and len(cols)>=3 else '-> CHECK')
        cards = pg.evaluate("document.querySelectorAll('.zw-pp.editing .zw-slot.edit, .zw-pp.editing .zw-grab, .zw-pp.editing [data-sid]').length")
        print(w,'draggable cards found:',cards)
        # context menu on a card must be cancelled
        prevented = pg.evaluate("""()=>{ const el=document.querySelector('.zw-pp.editing [data-sid], .zw-pp.editing .zw-slot.edit'); if(!el) return 'no card'; const ev=new MouseEvent('contextmenu',{bubbles:true,cancelable:true}); el.dispatchEvent(ev); return ev.defaultPrevented; }""")
        print(w,'long-press/context menu prevented:',prevented)
        pg.screenshot(path=f'/tmp/custom_{w}.png')
        print(w,'errors:',errs[:3])
        ctx.close()
    b.close()
