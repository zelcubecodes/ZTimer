# APPROXIMATE layout check for the Android timer screen. It resolves the real XML and dimension files for several screen sizes
# and reports views that fall off the screen or overlap. It is a rough stand-in for a device (text sizes are estimated).
# Run:  python3 tests/layout/timer_layout_check.py
import xml.etree.ElementTree as ET, re, sys
A='http://schemas.android.com/apk/res/android'; T='http://schemas.android.com/tools'
import os
RES=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..','app','src','main','res')+'/'
def dimens(sw, land):
    # resolve like Android: values < sw600 < sw840 < sw600-land < sw840-land (most specific that matches wins, per name)
    order=['values']
    if sw>=600: order.append('values-sw600dp')
    if sw>=840: order.append('values-sw840dp')
    if sw>=600 and land: order.append('values-sw600dp-land')
    if sw>=840 and land: order.append('values-sw840dp-land')
    d={}
    for q in order:
        try: root=ET.parse(RES+q+'/timer_dimens.xml').getroot()
        except Exception: continue
        for e in root:
            d[e.get('name')]=e.text.strip()
    return d
def num(v,D,default=0):
    if v is None: return default
    if v.startswith('@dimen/'): v=D.get(v[7:],'0dp')
    if v.startswith('?'): return {'actionBarPadding':70,'tabBarPadding':58,'actionBarSize':56,'qaButtonSize':40}.get(v[1:],40)
    m=re.match(r'(-?[\d.]+)(dp|sp|dip)?',v); return float(m.group(1)) if m else default
def pick_layout(sw,W,H,name):
    land=W>H; cands=[]
    cands.append((RES+'layout/'+name,0))
    if land: cands.append((RES+'layout-land/'+name,1))
    if sw>=600 and land: cands.append((RES+'layout-sw600dp-land/'+name,3))
    if sw>=600: cands.append((RES+'layout-sw600dp/'+name,2))
    if sw>=600 and W>=720: cands.append((RES+'layout-sw600dp-w720dp/'+name,4))
    import os
    cands=[c for c in cands if os.path.exists(c[0])]
    # precedence: sw-qualified beats unqualified; among sw ones the more specific (more qualifiers) wins
    def rank(c):
        p=c[0]; return (('sw600dp' in p), p.count('-'))
    return max(cands,key=rank)[0]
def solve(path,W,H,D):
    root=ET.parse(path).getroot(); kids=[]
    for e in root:
        a=(lambda k,e=e: e.get('{%s}%s'%(A,k)))
        vid=(a('id') or '').split('/')[-1]
        tag=e.tag.split('.')[-1]
        if tag=='include':
            lay=e.get('layout'); tag='include:'+lay.split('/')[-1]
        text=e.get('{%s}text'%T) or a('text') or ''
        size=num(a('textSize') or '14sp',D,14)
        kids.append(dict(id=vid or tag,tag=tag,a=a,text=text,size=size,e=e))
    ids={k['id']:k for k in kids}
    R={}
    def wh(k):
        a=k['a']; w=a('layout_width'); h=a('layout_height')
        lines=(k['text'].replace('\\n','\n').split('\n') if k['text'] else [''])
        tw=max(len(l) for l in lines)*k['size']*0.56+num(a('paddingLeft'),D)+num(a('paddingRight'),D)
        th=len(lines)*k['size']*1.25*float(a('lineSpacingMultiplier') or 1)+num(a('paddingTop'),D)+num(a('paddingBottom'),D)
        if k['tag'].startswith('include:item_scramble_box'): tw,th=0,110
        if k['tag'].startswith('include:item_qa_buttons'): tw,th=5*40,40+num(D.get('timer_qa_pad'),D)
        if k['id'] in ('qa_undo',): tw,th=40,40
        if k['id']=='clockSpacer': tw=0;th=num(h,D)
        if k['tag']=='LinearLayout': tw,th=40,40+num(a('paddingTop'),D)
        if k['id']=='chronometer': tw=0;th=num(h,D)
        return w,h,tw,th
    for k in kids:
        R[k['id']]=dict(l=None,r=None,t=None,b=None,w=None,h=None)
    for _ in range(12):
        for k in kids:
            a=k['a']; r=R[k['id']]; w,h,tw,th=wh(k)
            ml,mr,mt,mb=[num(a('layout_margin'+s),D) for s in ('Left','Right','Top','Bottom')]
            m=num(a('layout_margin'),D)
            if m: ml=mr=mt=mb=m
            def ref(n): return R.get(a(n).split('/')[-1]) if a(n) else None
            def isT(n): return a(n)=='true'
            # horizontal
            L=Rr=None
            if isT('layout_alignParentLeft'): L=ml
            if ref('layout_toRightOf') and ref('layout_toRightOf')['r'] is not None: L=ref('layout_toRightOf')['r']+ml
            if ref('layout_alignLeft') and ref('layout_alignLeft')['l'] is not None: L=ref('layout_alignLeft')['l']+ml
            if isT('layout_alignParentRight'): Rr=W-mr
            if ref('layout_toLeftOf') and ref('layout_toLeftOf')['l'] is not None: Rr=ref('layout_toLeftOf')['l']-mr
            if ref('layout_alignRight') and ref('layout_alignRight')['r'] is not None: Rr=ref('layout_alignRight')['r']-mr
            fw= num(w,D) if (w not in ('match_parent','wrap_content','fill_parent',None)) else None
            if w=='match_parent':
                L=ml if L is None else L; Rr=W-mr if Rr is None else Rr
            if fw is not None:
                if L is None and Rr is not None: L=Rr-fw
                if Rr is None and L is not None: Rr=L+fw
                if L is None and Rr is None:
                    if isT('layout_centerHorizontal') or isT('layout_centerInParent'): L=(W-fw)/2;Rr=L+fw
                    else: L=ml;Rr=L+fw
                if L is not None and Rr is not None and w and not w.startswith('@dimen') and False: pass
            elif w=='wrap_content' or w is None:
                if L is not None and Rr is not None: pass
                elif L is not None: Rr=L+tw
                elif Rr is not None: L=Rr-tw
                else:
                    if isT('layout_centerHorizontal') or isT('layout_centerInParent'): L=(W-tw)/2;Rr=L+tw
                    else: L=ml;Rr=L+tw
            r['l'],r['r']=L,Rr
            # vertical
            Tp=Bt=None
            if isT('layout_alignParentTop'): Tp=mt
            if ref('layout_below') and ref('layout_below')['b'] is not None: Tp=ref('layout_below')['b']+mt
            if ref('layout_alignTop') and ref('layout_alignTop')['t'] is not None: Tp=ref('layout_alignTop')['t']+mt
            if ref('layout_alignBaseline') and ref('layout_alignBaseline')['t'] is not None:
                an=ref('layout_alignBaseline'); Tp=an['t']+(an['b']-an['t'])*0.5+0.33*ids[a('layout_alignBaseline').split('/')[-1]]['size']*0 + 0.2*(an['b']-an['t'])
            if isT('layout_alignParentBottom'): Bt=H-mb
            if ref('layout_above') and ref('layout_above')['t'] is not None: Bt=ref('layout_above')['t']-mb
            if ref('layout_alignBottom') and ref('layout_alignBottom')['b'] is not None: Bt=ref('layout_alignBottom')['b']-mb
            fh= num(h,D) if (h not in ('match_parent','wrap_content','fill_parent',None)) else None
            if h=='match_parent':
                Tp=mt if Tp is None else Tp; Bt=H-mb if Bt is None else Bt
            elif fh is not None:
                if Tp is None and Bt is not None: Tp=Bt-fh
                if Bt is None and Tp is not None: Bt=Tp+fh
                if Tp is None and Bt is None:
                    if isT('layout_centerVertical') or isT('layout_centerInParent'): Tp=(H-fh)/2;Bt=Tp+fh
                    else: Tp=mt;Bt=Tp+fh
            else:
                if Tp is not None and Bt is not None: pass
                elif Tp is not None: Bt=Tp+th
                elif Bt is not None: Tp=Bt-th
                else:
                    if isT('layout_centerVertical') or isT('layout_centerInParent'): Tp=(H-th)/2;Bt=Tp+th
                    else: Tp=mt;Bt=Tp+th
            r['t'],r['b']=Tp,Bt
    return kids,R
SHOW=['clockSpacer','scramble_box','congratsText','chronometer','diffText','lapTimeText','qa_layout','include:item_qa_buttons.xml','scramble_img','sessionDetailTextOther','sessionDetailTextAverage','detail_average_record_message','sessionRecentResultText','serial_status_message','ble_status_message','multi_phase_status_message','expanded_image','panelAnchor','inspection_text']
def report(W,H,label,draw=None):
    sw=min(W,H); D=dimens(sw,W>H); path=pick_layout(sw,W,H,'fragment_timer.xml')
    kids,R=solve(path,W,H,D)
    print('\n==',label,f'{W}x{H}dp sw{sw}','->',path.replace(RES,''))
    vis=[k for k in kids if k['id'] in SHOW and k['id'] not in ('expanded_image','panelAnchor','inspection_text','congratsText','detail_average_record_message') ]
    probs=[]
    for k in vis:
        r=R[k['id']]
        if None in (r['l'],r['r'],r['t'],r['b']): probs.append((k['id'],'unresolved')); continue
        if r['l']<-1 or r['t']<-1 or r['r']>W+1 or r['b']>H+1: probs.append((k['id'],'off screen',[round(x) for x in (r['l'],r['t'],r['r'],r['b'])]))
    # overlaps between text blocks that should not overlap
    names=[k['id'] for k in vis]
    for i in range(len(names)):
        for j in range(i+1,len(names)):
            a=R[names[i]]; b=R[names[j]]
            if None in a.values() or None in b.values(): continue
            ov=min(a['r'],b['r'])-max(a['l'],b['l']); oh=min(a['b'],b['b'])-max(a['t'],b['t'])
            if ov>4 and oh>4 and not ({names[i],names[j]}&{'chronometer','diffText'} and {names[i],names[j]}=={'chronometer','diffText'}) and not ({names[i],names[j]}=={'lapTimeText','chronometer'}):
                probs.append(('overlap',names[i],names[j],round(ov),round(oh)))
    for k in vis:
        r=R[k['id']]; print(f"  {k['id']:34s} x {r['l']:7.0f}..{r['r']:7.0f}  y {r['t']:6.0f}..{r['b']:6.0f}")
    print('  PROBLEMS:',probs if probs else 'none found')
    if draw:
        from PIL import Image, ImageDraw
        s=0.6; im=Image.new('RGB',(int(W*s),int(H*s)),'#35566a'); dr=ImageDraw.Draw(im)
        cols=['#e07a5f','#f2cc8f','#81b29a','#9a8c98','#6d9dc5','#cdb4db','#ffafcc','#bde0fe','#a2d2ff','#ffd6a5','#caffbf','#fdffb6']
        for n,k in enumerate(vis):
            r=R[k['id']]; dr.rectangle([r['l']*s,r['t']*s,r['r']*s,r['b']*s],outline='white',fill=cols[n%len(cols)]+'99' if False else None)
            dr.rectangle([r['l']*s,r['t']*s,r['r']*s,r['b']*s],fill=cols[n%len(cols)])
            dr.text((r['l']*s+4,r['t']*s+2),k['id'][:24],fill='black')
        im.save(draw)
if __name__=='__main__':
    for W,H,label,f in [(411,891,'phone portrait',None),(891,411,'phone landscape',None),(800,1280,'tablet 10in portrait',None),(1280,800,'tablet 10in landscape',None),(1024,600,'tablet 7in landscape',None),(600,1024,'tablet 7in portrait',None),(1600,900,'big tablet landscape',None)]:
        report(W,H,label,f)
