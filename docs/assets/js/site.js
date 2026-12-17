/*
 * TV Mirror site motion (GSAP 3.15: ScrollTrigger, SplitText, DrawSVG).
 * The page is complete without this file. It adds three things:
 *   1. the intro: the headline rises, the TV switches on, the iPhone's and the Mac's signals reach it;
 *   2. "How it works": the TV and phone follow the step you're reading;
 *   3. the spec sheet's measured numbers count up once.
 * With "reduce motion" on, the steps still switch, instantly, and nothing moves.
 */
(function () {
  'use strict';

  var root = document.documentElement;
  var EASE = 'power3.out';
  var FADE = 0.45;

  function reveal() { root.classList.remove('js-pending'); }

  wireCopyButtons();

  if (!window.gsap || !window.ScrollTrigger || !window.SplitText || !window.DrawSVGPlugin) {
    reveal();
    return;
  }
  gsap.registerPlugin(ScrollTrigger, SplitText, DrawSVGPlugin);

  gsap.matchMedia().add(
    { motion: '(prefers-reduced-motion: no-preference)', reduce: '(prefers-reduced-motion: reduce)' },
    function (ctx) {
      var motion = ctx.conditions.motion;
      if (motion) intro(); else reveal();
      story(ctx, motion);
      if (motion) countUp();
    }
  );

  /* 1. Intro: one orchestrated moment. */
  function intro() {
    var split = SplitText.create('.hero__title', { type: 'lines', mask: 'lines' });
    var copy = ['.hero__lede', '.hero__actions', '.hero__status'];

    gsap.set(split.lines, { yPercent: 105 });
    gsap.set(copy, { autoAlpha: 0, y: 16 });
    gsap.set('.hero .tv__picture', { scaleX: 0, scaleY: 0.008 });
    gsap.set('.hero .tv__flash', { opacity: 1 });
    gsap.set('.hero__glow', { opacity: 0 });
    gsap.set('.hero__phone', { autoAlpha: 0, x: -48, y: 36, rotation: -8 });
    gsap.set('.hero__mac', { autoAlpha: 0, x: 48, y: 36, rotation: 6 });
    gsap.set('.hero__arcs path', { drawSVG: '0%' });
    reveal();

    gsap.timeline({ defaults: { ease: EASE }, onComplete: function () { split.revert(); } })
      .to(split.lines, { yPercent: 0, duration: 1.05, ease: 'power4.out', stagger: 0.1 })
      .to(copy, { autoAlpha: 1, y: 0, duration: 0.7, stagger: 0.08 }, 0.45)
      // The TV switches on: a bright line opens into the picture.
      .to('.hero .tv__picture', { scaleX: 1, duration: 0.32, ease: 'power2.out' }, 0.55)
      .to('.hero .tv__picture', { scaleY: 1, duration: 0.6, ease: 'expo.out' }, '>')
      .to('.hero .tv__flash', { opacity: 0, duration: 0.7, ease: 'power1.out' }, '<0.08')
      .to('.hero__glow', { opacity: 1, duration: 1.6, ease: 'power1.out' }, '<')
      // ...and it's showing what the iPhone and the Mac show.
      .to('.hero__phone', { autoAlpha: 1, x: 0, y: 0, rotation: 0, duration: 1 }, '<0.15')
      .to('.hero__mac', { autoAlpha: 1, x: 0, y: 0, rotation: 0, duration: 1 }, '<0.12')
      .to('.hero__arcs path', { drawSVG: '100%', duration: 0.55, stagger: 0.13, ease: 'power2.out' }, '<0.5');
  }

  /* 2. How it works: the stage follows the step in view. */
  function story(ctx, motion) {
    var stage = document.querySelector('.story__stage');
    if (!stage) return;
    root.classList.add('story-live');

    var screen = stage.querySelector('.phone__screen');
    var phone = stage.querySelector('.story__phone');
    var tap = stage.querySelector('.tap');
    var tvLayers = gsap.utils.toArray('[data-tv]', stage);
    var phoneLayers = gsap.utils.toArray('[data-ph]', stage);
    var glows = gsap.utils.toArray('[data-glow]', stage);
    var steps = gsap.utils.toArray('.step');
    var digits = gsap.utils.toArray('.code__boxes b', stage);

    var STATES = {
      1: { tv: 'ready-first', phone: 'home', glow: 'app' },
      2: { tv: 'ready', phone: 'cc', glow: 'app', press: '[data-target="cc"]' },
      3: { tv: 'ready', phone: 'list', glow: 'app', press: '[data-target="list"]' },
      4: { tv: 'code', phone: 'code', glow: 'app', typing: true },
      5: { tv: 'mirror-portrait', phone: 'photo', glow: 'lake', turn: true }
    };
    var current = 0;
    var tl;

    // Centre of an element inside the phone screen, from layout (ignores the phone's rotation).
    function centreIn(el) {
      var x = el.offsetWidth / 2, y = el.offsetHeight / 2, n = el;
      while (n && n !== screen) { x += n.offsetLeft; y += n.offsetTop; n = n.offsetParent; }
      return { x: x, y: y };
    }

    function crossfade(t, layers, attr, name) {
      layers.forEach(function (el) {
        t.to(el, { autoAlpha: el.getAttribute(attr) === name ? 1 : 0, duration: FADE, ease: 'power1.inOut' }, 0);
      });
    }

    ctx.add('go', function (n) {
      if (n === current) return;
      current = n;
      var s = STATES[n];
      steps.forEach(function (step, i) { step.classList.toggle('is-active', i === n - 1); });
      stage.querySelectorAll('.is-pressed').forEach(function (el) { el.classList.remove('is-pressed'); });
      if (tl) tl.kill();

      tl = gsap.timeline();
      tl.to(phone, { rotation: 0, x: 0, y: 0, duration: 0.5, ease: 'power2.inOut' }, 0);
      crossfade(tl, tvLayers, 'data-tv', s.tv);
      crossfade(tl, phoneLayers, 'data-ph', s.phone);
      crossfade(tl, glows, 'data-glow', s.glow);

      if (s.press) {
        var target = stage.querySelector(s.press);
        var c = centreIn(target);
        tl.set(tap, { left: c.x, top: c.y }, 0)
          .fromTo(tap, { scale: 0.2, autoAlpha: 0.75 }, { scale: 1.7, autoAlpha: 0, duration: 0.6, ease: 'power2.out' }, 0.75)
          .add(function () { target.classList.add('is-pressed'); }, 0.8);
      }

      if (s.typing) {
        tl.set(digits, { autoAlpha: 0, scale: 0.4 }, 0);
        digits.forEach(function (d, i) {
          var key = stage.querySelector('[data-key="' + d.textContent + '"]');
          var at = 0.85 + i * 0.42;
          tl.add(function () { key.classList.add('is-pressed'); }, at)
            .to(d, { autoAlpha: 1, scale: 1, duration: 0.24, ease: 'back.out(2.6)' }, at)
            .add(function () { key.classList.remove('is-pressed'); }, at + 0.2);
        });
      }

      if (s.turn) {
        // Upright first (the TV shows a tall picture), then turned sideways (it fills the TV).
        tl.to(phone, { rotation: -90, x: '-18%', y: '24%', duration: 0.85, ease: 'power3.inOut' }, 1.7)
          .to('[data-ph="photo"]', { autoAlpha: 0, duration: 0.25 }, 2.25)
          .to('[data-ph="photo-land"]', { autoAlpha: 1, duration: 0.25 }, 2.25)
          .to('[data-tv="mirror-portrait"]', { autoAlpha: 0, duration: 0.55 }, 2.3)
          .to('[data-tv="mirror-land"]', { autoAlpha: 1, duration: 0.55 }, 2.3);
      }

      if (!motion) tl.progress(1);
    });

    // Start from step 1's picture without animating.
    current = 0;
    ctx.go(1);
    tl.progress(1);

    steps.forEach(function (step, i) {
      ScrollTrigger.create({
        trigger: step,
        start: 'top 62%',
        end: 'bottom 62%',
        onToggle: function (self) { if (self.isActive) ctx.go(i + 1); }
      });
    });

    if (motion) {
      gsap.fromTo('.story__fill', { scaleY: 0 }, {
        scaleY: 1,
        ease: 'none',
        scrollTrigger: { trigger: '.story__steps', start: 'top 62%', end: 'bottom 62%', scrub: 0.6 }
      });
    }
  }

  /* 3. The measured numbers count up once, when the spec sheet comes into view. */
  function countUp() {
    var els = gsap.utils.toArray('[data-count]');
    els.forEach(function (el) { el.textContent = '0'; });
    ScrollTrigger.create({
      trigger: '.sheet-spec',
      start: 'top 78%',
      once: true,
      onEnter: function () {
        els.forEach(function (el) {
          var n = { v: 0 };
          gsap.to(n, {
            v: Number(el.getAttribute('data-count')),
            duration: 1.2,
            ease: 'power2.out',
            onUpdate: function () { el.textContent = String(Math.round(n.v)); }
          });
        });
      }
    });
  }

  /* Copy buttons on the code blocks. */
  function wireCopyButtons() {
    Array.prototype.forEach.call(document.querySelectorAll('.code__copy'), function (btn) {
      btn.setAttribute('aria-live', 'polite');
      btn.addEventListener('click', function () {
        var text = btn.parentNode.querySelector('code').textContent;
        function done(ok) {
          btn.textContent = ok ? 'Copied' : 'Select the text to copy';
          if (ok && window.gsap) gsap.fromTo(btn, { scale: 0.88 }, { scale: 1, duration: 0.45, ease: 'back.out(3)' });
          setTimeout(function () { btn.textContent = 'Copy'; }, 1800);
        }
        if (navigator.clipboard && navigator.clipboard.writeText) {
          navigator.clipboard.writeText(text).then(function () { done(true); }, function () { done(false); });
        } else {
          done(false);
        }
      });
    });
  }
})();
