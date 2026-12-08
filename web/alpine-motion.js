const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
const clamp = value => Math.max(-1, Math.min(1, value));
const glassControls = 'button, .button, .icon-button, .back-link, .sidebar-link, .quiz-card, .profile-link, .dock-tab, .arcade-dock, summary, .upload-zone';
const glassPanel = document.querySelector('#glass-options');
const transparency = document.querySelector('#glass-transparency');
const percentage = document.querySelector('#glass-percentage');
const glassStorageKey = 'smartquiz-glass-transparency';

function previewTransparency() {
  const amount = transparency.valueAsNumber;
  document.documentElement.style.setProperty('--glass-level', amount / 100);
  percentage.value = `${amount}%`;
}

try {
  const saved = localStorage.getItem(glassStorageKey);
  if (saved !== null) transparency.value = saved;
} catch {
  // The slider still works when persistence is unavailable.
}
previewTransparency();
transparency.addEventListener('input', previewTransparency);
transparency.addEventListener('change', () => {
  try { localStorage.setItem(glassStorageKey, transparency.value); } catch {}
});
window.addEventListener('storage', event => {
  if (event.key !== glassStorageKey) return;
  transparency.value = event.newValue ?? transparency.defaultValue;
  previewTransparency();
});

if (typeof glassPanel.showPopover === 'function') {
  glassPanel.hidden = false;
  window.addEventListener('hashchange', () => glassPanel.hidePopover());
} else {
  glassPanel.removeAttribute('popover');
  let opener;
  const closeGlassPanel = (returnFocus = false) => {
    glassPanel.hidden = true;
    opener?.setAttribute('aria-expanded', 'false');
    if (returnFocus) opener?.focus();
  };
  document.addEventListener('click', event => {
    const toggle = event.target.closest('.glass-open');
    if (toggle) {
      if (!glassPanel.hidden) return closeGlassPanel(true);
      opener = toggle;
      glassPanel.hidden = false;
      opener.setAttribute('aria-expanded', 'true');
      transparency.focus();
    } else if (event.target.closest('.glass-close')) {
      closeGlassPanel(true);
    } else if (!glassPanel.contains(event.target)) {
      closeGlassPanel();
    }
  });
  document.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !glassPanel.hidden) closeGlassPanel(true);
  });
  window.addEventListener('hashchange', () => closeGlassPanel());
}

let pointer = null;
let nextFrame = 0;
let greetedGuide = null;
let greetingTimer = 0;

function activeGuide() {
  return document.body.dataset.view === 'login' ? document.querySelector('.sheep-guide') : null;
}

function revealSheepFace(image) {
  image.decode().then(() => image.parentElement?.classList.add('sheep-ready'), () => {});
}

document.addEventListener('load', event => {
  if (event.target.matches?.('.sheep-art')) revealSheepFace(event.target);
}, true);
const initialSheep = document.querySelector('.sheep-art');
if (initialSheep?.complete && initialSheep.naturalWidth) revealSheepFace(initialSheep);

function drawFace() {
  nextFrame = 0;
  const guide = activeGuide();
  if (!guide) return;

  if (document.activeElement?.hasAttribute('data-private-field')) {
    guide.dataset.mood = 'private';
    return;
  }

  const bounds = guide.getBoundingClientRect();
  const faceX = bounds.left + bounds.width * .492;
  const faceY = bounds.top + bounds.height * .251;
  const dx = pointer ? pointer.x - faceX : 0;
  const dy = pointer ? pointer.y - faceY : 0;
  const gazeX = clamp(dx / (bounds.width * .82));
  const gazeY = clamp(dy / (bounds.height * .76));
  guide.style.setProperty('--look-x', gazeX * bounds.width * .017 + 'px');
  guide.style.setProperty('--look-y', gazeY * bounds.width * .013 + 'px');

  if (greetedGuide === guide || (pointer && Math.hypot(dx, dy) < bounds.width * .39)) {
    guide.dataset.mood = 'delighted';
  } else if (!pointer) {
    guide.dataset.mood = 'calm';
  } else {
    const lookingFar = Math.hypot(dx, dy) > bounds.width * 1.8 || dy < -bounds.height * .57;
    guide.dataset.mood = lookingFar ? 'curious' : 'smile';
  }
}

function queueFace() {
  if (!nextFrame) nextFrame = requestAnimationFrame(drawFace);
}

document.addEventListener('pointermove', event => {
  if (event.pointerType === 'touch') return;
  if (!reduceMotion.matches) {
    const control = event.target.closest?.(glassControls);
    if (control && !control.matches(':disabled, [aria-disabled="true"]')) {
      const surface = control.querySelector('.sheep-greeting') || control;
      const bounds = surface.getBoundingClientRect();
      const x = 50 + clamp((event.clientX - bounds.left) / bounds.width * 2 - 1) * 50;
      const y = 50 + clamp((event.clientY - bounds.top) / bounds.height * 2 - 1) * 50;
      surface.style.setProperty('--glass-x', `${x}%`);
      surface.style.setProperty('--glass-y', `${y}%`);
    }
  }
  if (!activeGuide()) return;
  pointer = { x: event.clientX, y: event.clientY };
  queueFace();
}, { passive: true });

document.documentElement.addEventListener('pointerleave', () => {
  pointer = null;
  queueFace();
});

document.addEventListener('focusin', event => {
  if (event.target.hasAttribute('data-private-field')) drawFace();
});

document.addEventListener('focusout', event => {
  if (event.target.hasAttribute('data-private-field')) queueFace();
});

window.addEventListener('hashchange', () => {
  pointer = null;
  queueFace();
});

function showImpact(control, event) {
  const box = control.getBoundingClientRect();
  const x = event.detail ? event.clientX : box.left + box.width / 2;
  const y = event.detail ? event.clientY : box.top + box.height / 2;
  const burst = document.createElement('span');
  burst.className = 'impact';
  burst.setAttribute('aria-hidden', 'true');
  burst.style.left = x + 'px';
  burst.style.top = y + 'px';

  for (let index = 0; index < 2; index += 1) {
    const ring = document.createElement('i');
    ring.className = 'impact-ring';
    burst.append(ring);
  }

  const colors = ['#819c69', '#6d8f6a', '#a2b388', '#788d65'];
  for (let index = 0; index < colors.length; index += 1) {
    const ray = document.createElement('i');
    ray.className = 'impact-ray';
    ray.style.setProperty('--ray-angle', index * 90 - 22 + 'deg');
    ray.style.setProperty('--ray-reach', (index % 2 ? 64 : 88) + 'px');
    ray.style.setProperty('--ray-color', colors[index]);
    burst.append(ray);
  }
  document.body.append(burst);
  setTimeout(() => burst.remove(), 760);

  if (!control.matches('.sheep-guide, .quiz-card')) {
    const icon = control.querySelector('.dock-icon') || control;
    const isIcon = control.matches('.dock-tab, .icon-button');
    icon.animate([
      { scale: 1, offset: 0 },
      { scale: isIcon ? .76 : .91, offset: .19 },
      { scale: isIcon ? 1.22 : 1.055, offset: .53 },
      { scale: 1, offset: 1 },
    ], { duration: 450, easing: 'cubic-bezier(.22,.58,.26,1)' });
  }
}

document.addEventListener('click', event => {
  const control = event.target.closest('button, a.button, .dock-tab, .quiz-card, .profile-link, .icon-button, .sidebar-link, .back-link');
  if (!control || control.matches(':disabled, [aria-disabled="true"], .trend-point')) return;
  if (control.matches('.sheep-guide')) {
    greetedGuide = control;
    clearTimeout(greetingTimer);
    queueFace();
    greetingTimer = setTimeout(() => {
      greetedGuide = null;
      queueFace();
    }, 900);
  }
  if (!reduceMotion.matches) showImpact(control, event);
}, true);
