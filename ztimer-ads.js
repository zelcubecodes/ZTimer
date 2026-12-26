/* ZTimer: one small ad banner that is easy to close and easy to switch off.
 *
 * It stays hidden until you fill in your ad network details below (nothing is shown, nothing is loaded).
 * Rules it follows:
 *   - never on the timer, in a battle room, in settings or while solving
 *   - a close button (the X) hides it for 8 hours
 *   - Settings > General > "Show ads" turns it off for good
 *
 * Google AdSense example: client "ca-pub-1234567890123456" and the id of an ad unit (slot) "1234567890".
 * AdSense needs an approved site, usually on your own domain, and a privacy notice for visitors in some regions.
 */
(function () {
  'use strict';
  var CLIENT = '';   // <-- your AdSense publisher id, e.g. 'ca-pub-1234567890123456'
  var SLOT = '';     // <-- your ad unit id, e.g. '1234567890'
  var PAGES = { solves: 1, stats: 1, wca: 1, trainer: 1 };
  var HIDE_HOURS = 8;
  if (!CLIENT || !SLOT) return;

  function enabled() { try { var o = JSON.parse(localStorage.ztSet || '{}'); return o.showAds !== false; } catch (e) { return true; } }
  function snoozed() { try { return Date.now() < +localStorage.ztAdHideUntil; } catch (e) { return false; } }
  var box = null, loaded = false;

  function build() {
    box = document.createElement('div');
    box.id = 'zad';
    box.innerHTML = '<span class="zad-tag">Ad</span><button type="button" class="zad-x" aria-label="Close ad" title="Close ad">\u2715</button>' +
      '<ins class="adsbygoogle" style="display:block" data-ad-client="' + CLIENT + '" data-ad-slot="' + SLOT + '" data-ad-format="horizontal" data-full-width-responsive="true"></ins>';
    box.querySelector('.zad-x').addEventListener('click', function () {
      try { localStorage.ztAdHideUntil = String(Date.now() + HIDE_HOURS * 3600 * 1000); } catch (e) {}
      update();
    });
    document.body.appendChild(box);
  }
  function load() {
    if (loaded) return; loaded = true;
    var s = document.createElement('script');
    s.async = true; s.crossOrigin = 'anonymous';
    s.src = 'https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=' + encodeURIComponent(CLIENT);
    s.onload = function () { try { (window.adsbygoogle = window.adsbygoogle || []).push({}); } catch (e) {} };
    document.head.appendChild(s);
  }
  function update() {
    var page = document.documentElement.getAttribute('data-zpage') || '';
    var show = enabled() && !snoozed() && PAGES[page] && !document.documentElement.classList.contains('zt-insettings');
    if (show && !box) build();
    if (box) box.style.display = show ? 'flex' : 'none';
    document.documentElement.classList.toggle('zad-on', !!show);
    if (show) load();
  }
  setInterval(update, 800);
  update();
})();
