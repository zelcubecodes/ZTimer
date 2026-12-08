# Browser regression check (Playwright + Chromium). Start the site first:  python3 -m http.server 8765   (in the repository folder), then run: python3 tests/browser/customize_drag.py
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
    for w,mobile in ((1200,False),(820,True)):
        ctx=b.new_context(viewport={'width':w,'height':1000}, has_touch=mobile, is_mobile=mobile)
        pg=ctx.new_page(); pg.route("**/*", handler)
        pg.goto('http://localhost:8765/index.html', wait_until='load'); pg.wait_for_timeout(2500)
        pg.evaluate("document.querySelectorAll('#zbar > *')[4].click()"); pg.wait_for_timeout(1000)
        inp = pg.locator("input[type=text]:visible, input[type=search]:visible, input:not([type]):visible").first
        inp.fill('2012TEST01'); inp.press('Enter'); pg.wait_for_timeout(2500)
        pg.evaluate("[...document.querySelectorAll('button')].find(b=>/customi/i.test(b.textContent)).click()"); pg.wait_for_timeout(800)
        info = pg.evaluate("""()=>{ const c=[...document.querySelectorAll('.zw-pp.editing .zw-pleft .zw-slot.edit, .zw-pp.editing .zw-pleft [data-sid]')][0]; const t=document.querySelector('.zw-pp.editing .zw-pright'); if(!c||!t) return null; const a=c.getBoundingClientRect(), z=t.getBoundingClientRect(); return {sid:c.getAttribute('data-sid')||c.className, x:a.left+a.width/2, y:a.top+a.height/2, tx:z.left+z.width/2, ty:z.top+80}; }""")
        print(w,'dragging:',info and info['sid'])
        before = pg.evaluate("localStorage.ztWcaLayout || 'none'")
        if mobile:
            cdp = ctx.new_cdp_session(pg)
            def tp(t,x,y): cdp.send('Input.dispatchTouchEvent',{'type':t,'touchPoints':[{'x':x,'y':y}] if t!='touchEnd' else []})
            tp('touchStart',info['x'],info['y']); pg.wait_for_timeout(500)
            for i in range(1,13): tp('touchMove', info['x']+(info['tx']-info['x'])*i/12, info['y']+(info['ty']-info['y'])*i/12); pg.wait_for_timeout(30)
            tp('touchEnd',0,0)
        else:
            pg.mouse.move(info['x'],info['y']); pg.mouse.down(); pg.wait_for_timeout(450)
            pg.mouse.move(info['x']+10,info['y']+10,steps=3)
            pg.mouse.move(info['tx'],info['ty'],steps=14); pg.wait_for_timeout(100); pg.mouse.up()
        pg.wait_for_timeout(700)
        after = pg.evaluate("localStorage.ztWcaLayout || 'none'")
        import json
        a=json.loads(after) if after!='none' else {}
        print(w,'layout before:',before[:60],'| after col map:',a.get('col'),'| context menu opened:', False)
        ctx.close()
    b.close()
