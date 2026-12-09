const hero = document.querySelector('.hero');
const root = document.documentElement;
const finishOpening = () => root.classList.remove('hero-opening', 'hero-opening-playing');
const actions = hero.querySelector('.hero-actions');

actions.addEventListener('animationend', event => {
  if (event.target === actions && event.animationName === 'land-in') finishOpening();
});
hero.addEventListener('focusin', finishOpening, { once: true });
window.addEventListener('hashchange', finishOpening, { once: true });

// The title waits while the sound welcome screen is up (sound.js removes "sound-gate" when the visitor enters).
const gateOpen = () => new Promise(resolve => {
  if (!root.classList.contains('sound-gate')) return resolve();
  const watch = new MutationObserver(() => {
    if (!root.classList.contains('sound-gate')) { watch.disconnect(); resolve(); }
  });
  watch.observe(root, { attributes: true, attributeFilter: ['class'] });
});

if (root.classList.contains('hero-opening')) {
  // decode() can reject while the page waits behind the welcome screen (for example after a resize);
  // the image still loads, so the opening plays anyway.
  const landscape = hero.querySelector('.hero-landscape');
  const ready = landscape.decode().catch(() => (landscape.complete ? null : new Promise(done => {
    landscape.addEventListener('load', done, { once: true });
    landscape.addEventListener('error', done, { once: true });
  })));
  Promise.all([ready, document.fonts?.ready, gateOpen()]).then(() => {
    if (root.classList.contains('hero-opening')) root.classList.add('hero-opening-playing');
  }, finishOpening);
  gateOpen().then(() => setTimeout(() => {
    if (!root.classList.contains('hero-opening-playing')) finishOpening();   // safety net, as in index.html
  }, 6500));
}

const canvas = hero.querySelector('.hero-grass');
const context = canvas.getContext('2d');
const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');
const inks = ['#37691a', '#4d7c25', '#5f9125', '#99bd49', '#b7ce53'];
let blades = [];
let width = 0;
let height = 0;
let frame = 0;
let lastPaint = -Infinity;

function plantGrass() {
  let seed = 716;
  const random = () => {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
    return seed / 4294967296;
  };

  blades = [];
  const clumps = Math.ceil(width / 27);
  for (let index = 0; index < clumps; index += 1) {
    const x = (index + random()) * width / clumps;
    const depth = random() ** .65;
    const y = height * (.42 + .61 * depth);
    const reach = Math.min(57, height * (.075 + .29 * depth));
    const lean = -.32 + random() * .64;
    const count = 5 + Math.floor(random() * 7);

    for (let leaf = 0; leaf < count; leaf += 1) {
      blades.push({
        x: x + (random() - .5) * reach * .52,
        y: y + (random() - .5) * reach * .24,
        length: reach * (.4 + random() * .77),
        thickness: .56 + random() * (1.1 + depth * 1.8),
        lean: lean + (random() - .5) * .58,
        phase: random() * Math.PI * 2,
        frequency: .0005 + random() * .00054,
        flexibility: .22 + random() * .27,
        direction: random() > .24 ? 1 : -.55,
        ink: inks[Math.floor(random() * inks.length)],
        opacity: (.22 + random() * .36) * (.7 + depth * .3),
      });
    }
  }
  blades.sort((first, second) => first.y - second.y);
}

function paintGrass(time) {
  context.clearRect(0, 0, width, height);
  for (const blade of blades) {
    const { x, y, length, thickness } = blade;
    const sharedWind = Math.sin(time * .00064 - x * .006 + y * .019) * .27 * blade.direction;
    const leafSway = Math.sin(time * blade.frequency + blade.phase) * blade.flexibility;
    const breeze = sharedWind + leafSway;
    const tip = x + (blade.lean + breeze) * length;
    const top = y - length + Math.abs(tip - x) * .17;

    context.fillStyle = blade.ink;
    context.globalAlpha = blade.opacity;
    context.beginPath();
    context.moveTo(x - thickness, y);
    const bend = (tip - x) * .22;
    context.quadraticCurveTo(x - thickness + bend, y - length * .59, tip, top);
    context.quadraticCurveTo(x + thickness * 1.4 + bend, y - length * .43, x + thickness, y);
    context.closePath();
    context.fill();
  }
}

function animate(time) {
  if (time - lastPaint >= 15) {
    paintGrass(time);
    lastPaint = time;
  }
  frame = requestAnimationFrame(animate);
}

function syncMotion() {
  cancelAnimationFrame(frame);
  if (!width || !height || document.hidden) return;
  if (reducedMotion.matches) {
    paintGrass(0);
  } else {
    frame = requestAnimationFrame(animate);
  }
}

if (context) {
  const observer = new ResizeObserver(([entry]) => {
    ({ width, height } = entry.contentRect);
    if (width && height) {
      const resolution = Math.min(devicePixelRatio, 1.5, Math.sqrt(600000 / (width * height)));
      canvas.width = Math.ceil(width * resolution);
      canvas.height = Math.ceil(height * resolution);
      context.setTransform(resolution, 0, 0, resolution, 0, 0);
      plantGrass();
      lastPaint = -Infinity;
    }
    syncMotion();
  });
  observer.observe(canvas);
  document.addEventListener('visibilitychange', syncMotion);
}
reducedMotion.addEventListener('change', () => {
  if (reducedMotion.matches) finishOpening();
  if (context) syncMotion();
});
