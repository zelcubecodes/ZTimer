from playwright.sync_api import sync_playwright
import json
JS = """
() => {
  const bar = document.querySelector('#zactionbar'); if (!bar) return {err:'no bar'};
  const vis = e => { const r = e.getBoundingClientRect(); const cs = getComputedStyle(e); return r.width>0 && r.height>0 && cs.display!=='none' && cs.visibility!=='hidden'; };
  const parts = [...bar.children].filter(vis).map(e => { const r=e.getBoundingClientRect(); return {cls:e.className.toString().slice(0,30), l:Math.round(r.left), r:Math.round(r.right), t:Math.round(r.top), b:Math.round(r.bottom)}; });
  // text boxes inside the title
  const t = bar.querySelector('.za-title'); const kids = t ? [...t.children].map(e=>{const r=e.getBoundingClientRect(); return {cls:e.className.toString(), l:Math.round(r.left), r:Math.round(r.right), text:e.textContent}}) : [];
  const overlaps = [];
  for (let i=0;i<parts.length;i++) for (let j=i+1;j<parts.length;j++) { const a=parts[i], b=parts[j]; if (a.l < b.r-1 && b.l < a.r-1) overlaps.push([a.cls,b.cls]); }
  // does the title's text spill into a button?
  const spill = [];
  const tr = t ? t.getBoundingClientRect() : null;
  kids.forEach(k => parts.filter(p=>!p.cls.startsWith('za-title')).forEach(p => { if (k.l < p.r-1 && k.r > p.l+1 && Math.abs(((p.t+p.b)/2)-0) >= 0) { if (k.r > p.l && k.l < p.r) spill.push([k.text,p.cls]); } }));
  return {parts, kids, overlaps, spill};
}
"""
