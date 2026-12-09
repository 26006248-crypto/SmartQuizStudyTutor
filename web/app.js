/* SmartQuiz web interface.
   Markup and class names follow the SmartQuiz reference design (styles.css);
   every screen reads and writes real data through the Java backend's JSON API (see API.md). */
import { icon, paintIcons } from './icons.js';
import { sound } from './sound.js';
import { dayKey, formatDay, monthDays, moveDay, moveMonth, startOfMonth, startOfWeek, trendSegments } from './study-data.js';

// ================================================================== setup
const API_BASE = (localStorage.getItem('sq.api') ||
  (/^https?:$/.test(location.protocol) && location.host ? location.origin + '/api' : 'http://localhost:8080/api')).replace(/\/$/, '');

const landing = document.querySelector('#landing');
const workspace = document.querySelector('#workspace');
const sidebar = document.querySelector('#sidebar');
const header = document.querySelector('#workspace-header');
const main = document.querySelector('#workspace-main');
const dock = document.querySelector('#arcade-dock');
const toast = document.querySelector('#toast');
const sheepTemplate = document.querySelector('#sheep-template');
const landingLogin = document.querySelector('#landing-login');
const landingDashboard = document.querySelector('#landing-dashboard');

let user = null;
try { user = JSON.parse(localStorage.getItem('sq.user') || 'null'); } catch { user = null; }
let authToken = localStorage.getItem('sq.token') || ''; // signed login token from the server (accounts with a password or Google)
let aiConfigured = null;
let renderToken = 0;
let controller = null;
let lastRoute = '';
let toastTimer;
let draft = null; // AI-generated questions waiting for review on #/preview

const escapeHtml = value => String(value ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const esc = escapeHtml;
const qs = obj => '?' + new URLSearchParams(obj).toString();
const pct = n => (n == null || n < 0 ? '–' : Math.round(n) + '%');
const firstName = name => String(name || '').trim().split(/\s+/)[0] || String(name || '');
const letterOf = name => esc((String(name || '?').trim()[0] || '?').toUpperCase());
const isStudent = () => user && user.role === 'STUDENT';
const homeRoute = () => (user && user.role === 'INSTRUCTOR' ? 'bank' : 'dashboard');
const difficultyLabel = d => ({ EASY: 'Beginner', MEDIUM: 'Intermediate', HARD: 'Advanced' }[d] || d);
const typeLabel = t => ({ MCQ: 'Multiple choice', TF: 'True or false', SHORT: 'Short answer' }[t] || t);
const confidenceNumber = label => (/not sure/i.test(label) ? 1 : /very/i.test(label) ? 3 : 2);

// ================================================================== API
const authHeaders = (extra = {}) => (authToken ? { ...extra, Authorization: 'Bearer ' + authToken } : extra);

async function api(method, path, body) {
  let res;
  try {
    res = await fetch(API_BASE + path, {
      method,
      headers: authHeaders(body ? { 'Content-Type': 'application/json' } : {}),
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    const err = new Error(`Can't reach the SmartQuiz server at ${API_BASE}. Start it with --server, then reload.`);
    err.network = true;
    throw err;
  }
  return readReply(res, path);
}

/** Shared reply handling: JSON errors become exceptions; an expired login sends the user back to Log in. */
async function readReply(res, path) {
  let data = {};
  try { data = await res.json(); } catch { data = {}; }
  if (!res.ok || data.ok === false) {
    const err = new Error(data.error || `Request failed (HTTP ${res.status}).`);
    err.status = res.status;
    err.aiOffline = Boolean(data.aiOffline);
    if (res.status === 401 && user && !/^\/(login|register|auth\/)/.test(path)) sessionExpired(err.message);
    throw err;
  }
  return data;
}

function sessionExpired(message) {
  const back = location.hash.replace(/^#\//, '');
  setUser(null);
  announce(message || 'Please log in again.', true);
  location.hash = '#/login' + (back && !back.startsWith('login') ? qs({ next: back }) : '');
}

function setUser(next, token) {
  user = next ? { userId: next.userId, name: next.name, role: next.role, bio: next.bio || '', email: next.email || '',
    hasPassword: Boolean(next.hasPassword), google: Boolean(next.google) } : null;
  if (token !== undefined || !user) authToken = user ? token || '' : '';
  if (user) localStorage.setItem('sq.user', JSON.stringify(user));
  else localStorage.removeItem('sq.user');
  if (authToken) localStorage.setItem('sq.token', authToken);
  else localStorage.removeItem('sq.token');
  updateLanding();
}

// ================================================================== shared markup (reference design)
function link(href, label, glyph = '', variant = 'outline') {
  const graphic = glyph && !glyph.startsWith('arrow') && glyph !== 'chevron-right' ? icon(glyph, 17) : '';
  return '<a class="button button-' + variant + '" href="#/' + href + '">' + graphic + escapeHtml(label) + '</a>';
}

function wordmark() {
  return '<a class="brand" href="#" aria-label="SmartQuiz home"><img src="assets/brand.svg" alt="" width="38" height="38"><span>SmartQuiz</span></a>';
}

function pageTitle(title, detail, action = '') {
  return '<div class="page-title"><div><h1>' + escapeHtml(title) + '</h1>' + (detail ? '<p>' + escapeHtml(detail) + '</p>' : '') + '</div>' + action + '</div>';
}

function announce(message, isError = false) {
  toast.innerHTML = icon('info', 17) + '<span>' + escapeHtml(message) + '</span>';
  toast.classList.toggle('error', isError);
  toast.classList.add('visible');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => toast.classList.remove('visible'), isError ? 6500 : 4200);
}

async function busy(button, work, label = 'Working…') {
  if (!button) return work();
  const original = button.innerHTML;
  button.disabled = true;
  button.innerHTML = '<span class="spinner" aria-hidden="true"></span>' + escapeHtml(button.dataset.busy || label);
  try { return await work(); } finally {
    if (button.isConnected) { button.disabled = false; button.innerHTML = original; }
  }
}

function download(name, text) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url; a.download = name; document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

const emptyState = (glyph, text, action = '') => '<div class="empty-state">' + icon(glyph, 28) + '<p>' + text + '</p>' + action + '</div>';
const aiAnswer = r => `<div class="ai-answer">${r.fromAI
  ? '<span class="pill dark">' + icon('sparkles', 14) + ' AI tutor</span>'
  : '<span class="pill oat" title="' + esc(r.notice || '') + '">' + icon('info', 14) + ' Built-in help · AI offline</span>'}<p>${esc(r.text)}</p></div>`;

function quizCover(title) {
  const words = String(title).normalize('NFC').match(/[\p{L}\p{N}]+/gu) || [];
  const subject = words.join(' ').toLowerCase();
  const tone = Array.from(subject).reduce((value, letter) => (value + letter.codePointAt(0)) % 4, 0);
  let artwork;
  if (/\b(arrays?|index(?:ing|es)?|strings?)\b/u.test(subject)) {
    artwork = '<div class="cover-array">' + ['A', 'B', 'C', 'D'].map((value, index) => `<span><i>${index}</i><b>${value}</b></span>`).join('') + '</div>';
  } else if (/\b(loops?|iterat(?:e|ion|ive)|while|recursion)\b/u.test(subject)) {
    artwork = '<div class="cover-loop"><i></i><i></i><i></i><i></i><span></span></div>';
  } else if (/\b(conditionals?|conditions?|branch(?:ing|es)?|logic|selection|if)\b/u.test(subject)) {
    artwork = '<div class="cover-branch"><b>if</b><div><span>true</span><span>false</span></div></div>';
  } else {
    const initials = words.slice(0, 2).map(word => Array.from(word)[0].toUpperCase()).join('') || 'Q';
    artwork = '<div class="cover-title-mark"><span>' + escapeHtml(initials) + '</span></div>';
  }
  return '<div class="quiz-art cover-tone-' + tone + '" aria-hidden="true">' + artwork + '</div>';
}

// Mastery levels from the backend: Mastered, Almost Mastered, Learning, Needs Practice, Weak Topic.
const LEVEL = {
  'Mastered': ['green', 'mint'], 'Almost Mastered': ['blue', 'purple'], 'Learning': ['', 'neutral'],
  'Needs Practice': ['amber', 'oat'], 'Weak Topic': ['weak', 'clay'],
};
const levelOf = status => LEVEL[status] || ['', 'neutral'];

function masteryList(map, withDetail = false) {
  return map.map(s => {
    const amount = Math.round(s.accuracy);
    return `<div class="mastery-item ${levelOf(s.status)[0]}">
      <div><span>${esc(s.topic)} <span class="pill ${levelOf(s.status)[1]}">${esc(s.status)}</span></span><strong>${amount}%</strong></div>
      <div class="meter" role="meter" aria-label="${esc(s.topic)} mastery" aria-valuenow="${amount}" aria-valuemin="0" aria-valuemax="100"><span style="--amount:${Math.max(2, amount)}%"></span></div>
      ${withDetail ? `<p class="detail">${esc(s.course)} · ${s.correct}/${s.attempts} correct${s.guesses ? ` · ${s.guesses} guess${s.guesses === 1 ? '' : 'es'}` : ''}${s.hasProgress ? ` · before ${pct(s.beforeAccuracy)} → now ${pct(s.nowAccuracy)}` : ''}</p>` : ''}
    </div>`;
  }).join('');
}

const masteryLegend = () => '<div class="legend">' + [['Mastered', '85%+'], ['Almost Mastered', '70%+'], ['Needs Practice', '40%+'], ['Weak Topic', 'under 40%'], ['Learning', 'under 3 answers']]
  .map(([s, r]) => `<span class="pill ${levelOf(s)[1]}">${s} · ${r}</span>`).join('') + '</div>';

function metrics(d) {
  const time = d.studyMinutes >= 60 ? (d.studyMinutes / 60).toFixed(1) + 'h' : d.studyMinutes + 'm';
  const stats = [
    ['target', pct(d.attempts ? d.accuracy : -1), 'Overall accuracy', 'violet'],
    ['layers', d.quizzesCompleted, 'Quizzes completed', 'blue'],
    ['flame', d.streakDays + (d.streakDays === 1 ? ' day' : ' days'), d.activeToday ? 'Day streak · done today' : 'Day streak', 'amber'],
    ['clock', time, 'Study time', 'green'],
  ];
  return '<div class="stat-grid">' + stats.map(([glyph, value, label, tone]) => `
    <article class="stat-card ${tone}">
      <span class="stat-icon">${icon(glyph)}</span>
      <div><strong>${esc(value)}</strong><p>${esc(label)}</p></div>
    </article>`).join('') + '</div>';
}

function activityRows(quizzes) {
  return quizzes.map(s => `
    <div class="activity-row">
      <span class="activity-icon">${icon(s.finished ? 'check' : 'clock', 17)}</span>
      <div><strong>${esc(s.topic || s.course)}${s.mode === 'EXAM' ? ' · Exam' : ''}</strong><p>${esc(String(s.startedAt || '').slice(0, 10))} · ${s.finished ? pct(s.scorePercent) + ' accuracy' : `${s.answered}/${s.plannedCount} answered`}</p></div>
      <a class="icon-button" href="#/${s.finished ? 'results' : 'quiz'}/${esc(s.sessionId)}" aria-label="${s.finished ? 'Review' : 'Resume'} ${esc(s.topic || s.course)}">${icon('chevron-right', 17)}</a>
    </div>`).join('');
}

const playHref = (course, topic = '', extra = {}) => 'play' + qs({ course, topic, ...extra });

// ================================================================== views
async function viewLogin(ctx) {
  const content = user ? `
    <h1>Welcome back.</h1><p>You’re signed in as ${esc(user.name)} (${esc(user.userId)}).</p>
    <div class="login-actions">${link(homeRoute(), 'Open dashboard', 'dashboard', 'primary')}<button class="button button-outline" type="button" data-action="sign-out">Log out</button></div>` : `
    <h1>Log in</h1><p>Use your user ID or email and your password, or continue with Google.</p>
    <div class="google-slot" id="google-slot" hidden><div id="google-button"></div><p class="auth-divider"><span>or</span></p></div>
    <form class="login-form form-stack" id="login-form" novalidate>
      <label for="login-id">User ID or email</label>
      <div class="login-field">${icon('people', 18)}<input id="login-id" name="userId" placeholder="e.g. your matric number or name@email.com" autocomplete="username" maxlength="120" required></div>
      <label for="login-password">Password</label>
      <div class="login-field">${icon('lock', 18)}<input id="login-password" name="password" type="password" data-private-field placeholder="Leave empty for the demo accounts" autocomplete="current-password" maxlength="72"></div>
      <p class="login-error" id="login-error" role="status"></p>
      <button class="button button-primary login-submit" type="submit" data-busy="Logging in…">Log in</button>
    </form>
    <div class="demo-details">
      <div><strong>Demo student</strong><span>Shared demo · no password needed</span><code>S001</code></div>
      <button class="button button-outline" type="button" data-fill="S001">Fill details</button>
    </div>
    <div class="demo-details">
      <div><strong>Demo instructor</strong><span>Shared demo · no password needed</span><code>I001</code></div>
      <button class="button button-outline" type="button" data-fill="I001">Fill details</button>
    </div>
    <p class="muted small spaced">New here? <a class="text-link" href="#/register">Create a student account</a></p>`;
  if (!paint(ctx, `<section class="login-layout panel">
      <div class="login-copy">${content}</div>
      <div class="login-scene"><div class="login-guide">${sheepTemplate.innerHTML}</div></div>
    </section>`)) return;
  const form = main.querySelector('#login-form');
  if (!form) return;
  const errorLine = main.querySelector('#login-error');
  mountGoogleButton(ctx, 'signin_with', message => { errorLine.textContent = message; });
  main.addEventListener('click', event => {
    const fill = event.target.closest('[data-fill]');
    if (fill) {
      form.elements.userId.value = fill.dataset.fill;
      form.elements.password.value = '';
      form.elements.userId.focus({ preventScroll: true });
    }
  }, { signal: ctx.signal });
  form.addEventListener('input', () => { errorLine.textContent = ''; });
  form.addEventListener('submit', event => {
    event.preventDefault();
    const id = form.elements.userId.value.trim();
    if (!id) { errorLine.textContent = 'Enter your user ID or email.'; return; }
    busy(form.querySelector('[type=submit]'), async () => {
      try {
        const r = await api('POST', '/login', { userId: id, password: form.elements.password.value });
        signedIn(r, ctx.query.get('next'));
      } catch (err) { errorLine.textContent = err.message; }
    });
  });
}

/** After a successful login, registration or Google sign-in. */
function signedIn(reply, next, message) {
  setUser(reply.user, reply.token || '');
  announce(message || 'Welcome back, ' + firstName(reply.user.name) + '!');
  location.hash = '#/' + (next || homeRoute());
}

// ------------------------------------------------------------------ Google sign-in
// The button only appears when the server has GOOGLE_CLIENT_ID set. Google's script returns a signed ID token;
// the Java server checks it with Google before it trusts the email.
let googleConfig = null;
let googleScript = null;

async function loadGoogle() {
  if (googleConfig === null) {
    try { googleConfig = (await api('GET', '/auth/config')).googleClientId || ''; } catch { googleConfig = ''; }
  }
  if (!googleConfig) return null;
  if (!googleScript) {
    googleScript = new Promise((resolve, reject) => {
      const script = document.createElement('script');
      script.src = 'https://accounts.google.com/gsi/client';
      script.async = true;
      script.onload = () => resolve(window.google);
      script.onerror = () => { googleScript = null; reject(new Error('Could not load Google sign-in.')); };
      document.head.append(script);
    });
  }
  return googleScript;
}

async function mountGoogleButton(ctx, text, showError) {
  const slot = main.querySelector('#google-slot');
  if (!slot) return;
  let google;
  try { google = await loadGoogle(); } catch (err) { showError(err.message); return; }
  if (!google || ctx.signal.aborted || !slot.isConnected) return;
  google.accounts.id.initialize({
    client_id: googleConfig,
    callback: async response => {
      try {
        const r = await api('POST', '/auth/google', { credential: response.credential });
        if (r.isNew) signedIn(r, 'settings', 'Welcome, ' + firstName(r.user.name) + '! Add your matric number, faculty and programme here.');
        else signedIn(r, ctx.query.get('next'));
      } catch (err) { showError(err.message); }
    },
  });
  slot.hidden = false;
  google.accounts.id.renderButton(slot.querySelector('#google-button'),
    { theme: 'outline', size: 'large', shape: 'pill', text, width: Math.min(360, slot.clientWidth || 360) });
}

async function viewRegister(ctx) {
  if (!paint(ctx, `${pageTitle('Join SmartQuiz', 'Create your student profile. Any faculty, programme, year or semester.')}
    <section class="panel" style="max-width:720px">
      <div class="google-slot" id="google-slot" hidden><div id="google-button"></div><p class="auth-divider"><span>or sign up with a password</span></p></div>
      <form id="register-form" class="form-stack">
        <div class="form-row two"><label>User ID<input name="userId" placeholder="e.g. your matric number" maxlength="40" autocomplete="username" required></label>
          <label>Full name<input name="name" maxlength="80" autocomplete="name" required></label></div>
        <label>Email<input name="email" type="email" maxlength="120" autocomplete="email" placeholder="you@siswa.um.edu.my" required></label>
        <div class="form-row two"><label>Password<input name="password" type="password" minlength="8" maxlength="72" autocomplete="new-password" required></label>
          <label>Confirm password<input name="confirm" type="password" minlength="8" maxlength="72" autocomplete="new-password" required></label></div>
        <p class="muted small">At least 8 characters with a letter and a number. You can log in with your user ID or your email.</p>
        <div class="form-row two"><label>Matric number<input name="matric" maxlength="40" required></label>
          <label>Faculty<input name="faculty" placeholder="e.g. Faculty of Engineering" maxlength="80" required></label></div>
        <div class="form-row"><label>Programme<input name="programme" maxlength="80" required></label>
          <label>Year of study<input name="year" type="number" min="1" max="7" value="1" required></label>
          <label>Semester<input name="semester" type="number" min="1" max="3" value="1" required></label></div>
        <div class="form-actions"><button class="button button-primary" data-busy="Creating…">Create account</button>${link('login', 'I already have one', '', 'text')}</div>
      </form>
    </section>`)) return;
  const form = main.querySelector('#register-form');
  mountGoogleButton(ctx, 'signup_with', message => announce(message, true));
  form.addEventListener('submit', event => {
    event.preventDefault();
    const { confirm: repeat, ...f } = Object.fromEntries(new FormData(form));
    if (f.password !== repeat) { announce('The two passwords do not match.', true); form.elements.confirm.focus(); return; }
    if (f.password.length < 8 || !/[A-Za-z]/.test(f.password) || !/\d/.test(f.password)) {
      announce('Use at least 8 characters with a letter and a number.', true); form.elements.password.focus(); return;
    }
    busy(form.querySelector('button.button-primary'), async () => {
      try {
        const r = await api('POST', '/register', { ...f, year: Number(f.year), semester: Number(f.semester) });
        signedIn(r, 'settings', 'Account created. Add your courses to get started.');
      } catch (err) { announce(err.message, true); }
    });
  });
}

// ================================================================== study studio (Dashboard, Coach, Progress, Settings)
// Layout and markup follow the team design (study-space.css); every number comes from the Java backend.
const MOODS = [['productive', '😊', 'Productive'], ['relaxed', '😌', 'Relaxed'], ['overwhelmed', '😵', 'Overwhelmed'], ['motivated', '🥳', 'Motivated']];
const STUDY_PERIODS = [['daily', 'Daily'], ['weekly', 'Weekly'], ['monthly', 'Monthly']];
const fullDate = day => formatDay(day, { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric' });
const shortDate = day => formatDay(day, { month: 'short', day: 'numeric', year: 'numeric' });
const timeLabel = minutes => (minutes >= 60 ? `${Math.floor(minutes / 60)} h ${minutes % 60} min` : `${minutes} min`);
const accuracyLabel = accuracy => (accuracy == null ? '—' : `${accuracy}%`);
let selectedDay = dayKey();
let calendarMonth = startOfMonth(selectedDay);
let progressPeriod = 'daily';
let coachMessages = [];
const journalDrafts = new Map();

function studioHeader(page, title, description, action = '', date = '') {
  const tabs = isStudent()
    ? [['dashboard', 'Dashboard'], ['coach', 'Coach'], ['progress', 'Progress'], ['settings', 'Settings']]
    : [['bank', 'Question bank'], ['class', 'Class report'], ['settings', 'Settings']];
  return `<header class="studio-banner">
    <div class="studio-title">${date ? `<p class="studio-date">${esc(date)}</p>` : ''}
      <h1>${esc(title)}</h1><p>${esc(description)}</p></div>${action}
    </header>
    <nav class="studio-nav" aria-label="Study workspace">
      ${tabs.map(([id, label]) => `<a class="button studio-tab" href="#/${id}"${id === page ? ' aria-current="page"' : ''}>${label}</a>`).join('')}
    </nav>`;
}

const quizMinutes = s => {
  const ms = Date.parse(s.finishedAt) - Date.parse(s.startedAt);
  return Number.isFinite(ms) ? Math.min(180, Math.max(1, Math.round(ms / 60000))) : 1;
};

/** Activity per day from the backend: answers (timeline), logged study minutes and finished quizzes with their duration. */
async function loadStudyDays() {
  const [t, h] = await Promise.all([
    api('GET', '/timeline' + qs({ studentId: user.userId, days: 3650 })),
    api('GET', '/quiz/history' + qs({ studentId: user.userId })),
  ]);
  const days = new Map();
  const day = key => {
    if (!days.has(key)) days.set(key, { answered: 0, correct: 0, minutes: 0, quizzes: 0 });
    return days.get(key);
  };
  for (const x of t.days) {
    const e = day(x.date);
    e.answered += x.answered; e.correct += x.correct; e.minutes += x.studyMinutes;
  }
  for (const s of h.quizzes) {
    if (!s.finished || !s.finishedAt) continue;
    const e = day(s.finishedAt.slice(0, 10));
    e.quizzes += 1; e.minutes += quizMinutes(s);
  }
  return { days, sessions: h.quizzes };
}

function summarizeDays(days, start, end) {
  const sum = { answered: 0, correct: 0, minutes: 0, quizzes: 0 };
  for (const [key, v] of days) {
    if (key < start || key >= end) continue;
    sum.answered += v.answered; sum.correct += v.correct; sum.minutes += v.minutes; sum.quizzes += v.quizzes;
  }
  return { ...sum, accuracy: sum.answered ? Math.round(100 * sum.correct / sum.answered) : null };
}

function studyBuckets(days, period, today) {
  const weekly = period === 'weekly';
  const monthly = period === 'monthly';
  const count = weekly || monthly ? 6 : 7;
  return Array.from({ length: count }, (_, index) => {
    const offset = index - count + 1;
    const start = weekly ? moveDay(startOfWeek(today), offset * 7) : monthly ? moveMonth(today, offset) : moveDay(today, offset);
    const end = monthly ? moveMonth(start, 1) : moveDay(start, weekly ? 7 : 1);
    const label = formatDay(start, monthly ? { month: 'short' } : { month: 'short', day: 'numeric' });
    return { start, end, label, ...summarizeDays(days, start, end) };
  });
}

function studyCalendar(month, selected, active) {
  const today = dayKey();
  const headings = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
  return `<section class="panel study-calendar" aria-labelledby="study-calendar-title">
    <div class="panel-heading"><h2 id="study-calendar-title">Calendar</h2>
      <button type="button" class="filter-chip small-calendar-button" data-action="study-date" data-value="${today}" data-focus="today">Today</button></div>
    <div class="calendar-toolbar">
      <button type="button" class="icon-button cal-prev" data-action="study-month" data-value="-1" aria-label="Previous month">${icon('chevron-right', 16)}</button>
      <strong aria-live="polite">${formatDay(month, { month: 'long', year: 'numeric' })}</strong>
      <button type="button" class="icon-button" data-action="study-month" data-value="1" aria-label="Next month">${icon('chevron-right', 16)}</button>
    </div>
    <div class="calendar-grid" role="group" aria-label="Choose a study day">
      ${headings.map(day => `<abbr title="${day}">${day.slice(0, 2)}</abbr>`).join('')}
      ${monthDays(month).map(day => `<button type="button" class="calendar-day${day.slice(0, 7) !== month.slice(0, 7) ? ' adjacent-month' : ''}" data-action="study-date" data-value="${day}"
        aria-label="${fullDate(day)}${active.has(day) ? ', study activity' : ''}"${day === today ? ' aria-current="date"' : ''} aria-pressed="${day === selected}">
        ${Number(day.slice(-2))}${active.has(day) ? '<i aria-hidden="true"></i>' : ''}</button>`).join('')}
    </div>
    <p class="calendar-legend"><i aria-hidden="true"></i> Study activity</p>
  </section>`;
}

function jumpToStudySection(id) {
  const section = document.getElementById(id);
  section?.focus({ preventScroll: true });
  section?.scrollIntoView({ block: 'start', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' });
}

// ------------------------------------------------------------------ dashboard
async function viewDashboard(ctx) {
  const [d, c, sl, j, study] = await Promise.all([
    api('GET', '/dashboard' + qs({ studentId: user.userId })),
    api('GET', '/courses' + qs({ studentId: user.userId })),
    api('GET', '/study-logs' + qs({ studentId: user.userId })),
    api('GET', '/journal' + qs({ studentId: user.userId })),
    loadStudyDays(),
  ]);
  const journal = new Map(j.entries.map(e => [e.date, e]));
  // Newest first; the file keeps them in the order they were logged.
  const logs = sl.logs.slice().reverse().sort((a, b) => String(b.date).localeCompare(String(a.date)));
  const loggedMinutes = logs.reduce((sum, l) => sum + (Number(l.minutes) || 0), 0);
  const ns = d.nextStep || {};
  const xpPct = Math.round(d.xp * 100 / Math.max(1, d.xp + d.xpToNextLevel));

  const keep = r => {
    const e = r.entry;
    if (e.text || e.mood || e.goals.length) journal.set(e.date, e); else journal.delete(e.date);
  };

  const render = () => {
    const today = dayKey();
    const entry = journal.get(selectedDay) || { date: selectedDay, text: '', mood: '', goals: [], goalsDone: 0 };
    const active = new Set([
      ...[...study.days].filter(([, v]) => v.answered || v.minutes || v.quizzes).map(([key]) => key),
      ...[...journal.keys()],
    ]);
    const week = startOfWeek(selectedDay);
    const ranges = [[selectedDay, moveDay(selectedDay, 1)], [week, moveDay(week, 7)], [startOfMonth(selectedDay), moveMonth(selectedDay, 1)]];
    const onDay = study.sessions.filter(s => s.finished && String(s.finishedAt).slice(0, 10) === selectedDay);
    const archive = [...journal.values()].filter(e => e.text || e.mood).sort((a, b) => b.date.localeCompare(a.date)).slice(0, 6);
    const draftText = journalDrafts.get(selectedDay) ?? entry.text;
    return paint(ctx, `${studioHeader('dashboard', 'Welcome back, ' + firstName(user.name) + '.', 'Your study dashboard', link('notes', 'Upload lecture notes', 'upload'), fullDate(today))}
    <div class="studio-grid dashboard-grid">
      <div class="studio-col dashboard-left">
        ${studyCalendar(calendarMonth, selectedDay, active)}
        <nav class="panel quick-nav" aria-label="Dashboard shortcuts">
          ${[['learning-journal', 'notebook', 'Learning Journal'], ['study-goals', 'target', 'Study Goals'], ['learning-history', 'clock', 'Learning History'], ['study-log', 'book', 'Log Study Time']]
            .map(([id, glyph, label]) => `<button type="button" class="button" data-action="study-jump" data-value="${id}">${icon(glyph, 17)}${label}</button>`).join('')}
        </nav>
        ${user.bio ? `<section class="panel bio-card"><div class="panel-heading"><h2>Learning motto</h2></div><p>${esc(user.bio)}</p></section>` : ''}
        <section class="panel"><div class="panel-heading"><h2>Level ${d.level}</h2><span class="pill mint">${esc(d.levelTitle)}</span></div>
          <div class="meter" role="meter" aria-label="Experience" aria-valuenow="${xpPct}" aria-valuemin="0" aria-valuemax="100"><span style="--amount:${xpPct}%"></span></div>
          <p class="muted small" style="margin-top:6px">${d.xp} XP · ${d.xpToNextLevel} XP to the next level · ${d.streakDays} day streak</p>
          ${d.examCountdowns.length ? d.examCountdowns.map(e => `<div class="activity-row"><span class="activity-icon">${icon('clock', 16)}</span><div><strong>${esc(e)}</strong></div><span></span></div>`).join('')
            : `<p class="muted small" style="margin-top:6px">Add exam dates in ${'<a class="text-link" href="#/settings">Settings</a>'} to see countdowns.</p>`}
        </section>
      </div>
      <div class="studio-col dashboard-main">
        <section class="panel" aria-labelledby="learning-overview-title">
          <div class="panel-heading"><h2 id="learning-overview-title">Learning overview</h2>${link('progress', 'View progress', '', 'text')}</div>
          <p class="muted small study-period-date">Periods for ${shortDate(selectedDay)}</p>
          <div class="study-periods">${STUDY_PERIODS.map(([, label], index) => {
            const stats = summarizeDays(study.days, ...ranges[index]);
            return `<div class="stat-card study-period"><div><span>${label}</span><strong>${accuracyLabel(stats.accuracy)}</strong><p>${stats.quizzes} ${stats.quizzes === 1 ? 'quiz' : 'quizzes'} · ${timeLabel(stats.minutes)}</p></div></div>`;
          }).join('')}</div>
        </section>
        <section id="learning-journal" class="panel study-anchor" tabindex="-1" aria-labelledby="journal-title">
          <div class="panel-heading"><h2 id="journal-title">Learning journal</h2>${icon('notebook', 19)}</div>
          <form id="journal-form" class="form-stack">
            <label for="journal-entry">${fullDate(selectedDay)}</label>
            <textarea id="journal-entry" name="entry" rows="5" maxlength="3000" placeholder="What did you learn or complete? What felt difficult, and what will you try next?">${esc(draftText)}</textarea>
            <button type="submit" class="button button-primary" data-busy="Saving…">${icon('check', 17)} Save journal</button>
          </form>
        </section>
        <section id="learning-history" class="panel study-anchor" tabindex="-1" aria-labelledby="history-title">
          <div class="panel-heading"><h2 id="history-title">Learning history</h2></div>
          <h3>${shortDate(selectedDay)}</h3>${onDay.length ? activityRows(onDay) : '<p class="muted study-empty">No completed quizzes on this date.</p>'}
          <div class="journal-archive"><h3>Recent journal entries</h3>
            ${archive.length ? archive.map(e => {
              const mood = MOODS.find(([id]) => id === e.mood);
              return `<button type="button" class="button journal-preview" data-action="study-date" data-value="${e.date}" data-focus="journal">
                <strong>${shortDate(e.date)}</strong>${mood ? `<span>${mood[1]} ${mood[2]}</span>` : ''}
                ${e.text ? `<span class="journal-excerpt">${esc(e.text)}</span>` : ''}</button>`;
            }).join('') : '<p class="muted study-empty">Saved journal entries and moods will appear here.</p>'}
          </div>
        </section>
        <section id="study-log" class="panel study-anchor" tabindex="-1">
          <div class="panel-heading"><h2>Log a study session</h2></div>
          <form id="log-form" class="form-stack">
            <div class="form-row two"><label>Course<select name="course" required>${c.courses.map(x => `<option value="${esc(x.code)}">${esc(x.code)}</option>`).join('')}</select></label>
              <label>Topic<input name="topic" placeholder="e.g. Arrays" maxlength="60" required></label></div>
            <div class="form-row two"><label>Minutes<input type="number" name="minutes" min="1" max="1440" value="30" required></label>
              <label>Focus <span class="muted" id="focus-val">70</span>/100<input type="range" name="focus" min="0" max="100" value="70"></label></div>
            <button class="button button-primary" data-busy="Saving…" ${c.courses.length ? '' : 'disabled'}>Save session ${icon('check', 17)}</button>
            ${c.courses.length ? '' : '<p class="muted small">Add a course in <a class="text-link" href="#/settings">Settings</a> first.</p>'}
          </form>
          <div class="panel-heading spaced"><h2>Past sessions</h2>${logs.length ? `<span class="pill neutral">${logs.length} · ${loggedMinutes} min</span>` : ''}</div>
          ${logs.length ? logs.slice(0, 5).map(l => `<div class="activity-row"><span class="activity-icon">${icon('clock', 16)}</span>
              <div><strong>${esc(l.course)} · ${esc(l.topic)}</strong><p>${esc(l.date)} · ${Number(l.minutes) || 0} min${Number(l.focus) >= 0 ? ` · focus ${Number(l.focus)}/100` : ''}</p></div><span></span></div>`).join('')
            + (logs.length > 5 ? `<p class="muted small">Showing the 5 most recent of ${logs.length} sessions.</p>` : '')
            : '<p class="muted small">Sessions you log will appear here.</p>'}
        </section>
      </div>
      <div class="studio-col dashboard-right">
        <section id="study-goals" class="panel study-anchor" tabindex="-1" aria-labelledby="goals-title">
          <div class="panel-heading"><h2 id="goals-title">Daily goals</h2>${icon('target', 19)}</div>
          <p class="muted small">${shortDate(selectedDay)} · ${entry.goalsDone} of ${entry.goals.length} complete</p>
          ${entry.goals.length ? `<ul class="goal-list">${entry.goals.map(g => `<li><label class="goal-item">
            <input type="checkbox" data-study-task="${g.index}"${g.done ? ' checked' : ''}>
            <span>${esc(g.text)}</span></label></li>`).join('')}</ul>` : ''}
          <form id="study-goal-form" class="goal-form">
            <input name="goal" aria-label="New study goal" placeholder="Add a goal" maxlength="120" required>
            <button type="submit" class="icon-button" aria-label="Add goal">${icon('plus', 19)}</button>
          </form>
        </section>
        <section class="panel" aria-labelledby="mood-title">
          <div class="panel-heading"><h2 id="mood-title">Study mood</h2></div>
          <p class="muted small">${shortDate(selectedDay)}</p>
          <div class="mood-grid" role="group" aria-label="Choose your study mood">
            ${MOODS.map(([id, emoji, name]) => `<button type="button" class="button mood-button" data-action="study-mood" data-value="${id}" aria-pressed="${entry.mood === id}"><span aria-hidden="true">${emoji}</span>${name}</button>`).join('')}
          </div>
        </section>
        <section class="panel practice-card"><div class="panel-heading"><h2>Next practice</h2></div>
          <p>${esc(ns.text || 'Answer a few questions and SmartQuiz will suggest what to practise next.')}</p>
          ${ns.course ? link(playHref(ns.course, ns.topic || ''), ns.topic ? 'Practise ' + ns.topic : 'Start practice', 'play') : link('quizzes', 'Find a quiz', 'play')}</section>
        <section class="panel"><div class="panel-heading"><h2>Topic mastery</h2></div>
          ${d.knowledgeMap.length ? masteryList(d.knowledgeMap.slice(0, 6)) : '<p class="muted study-empty">Answer a few questions to build your knowledge map.</p>'}</section>
      </div>
    </div>`);
  };

  if (!render()) return;
  const selectDay = (day, destination) => {
    selectedDay = day;
    calendarMonth = startOfMonth(day);
    render();
    if (destination === 'journal') jumpToStudySection('learning-journal');
    else if (destination === 'today') main.querySelector('[data-focus="today"]')?.focus({ preventScroll: true });
    else main.querySelector('.calendar-day[aria-pressed="true"]')?.focus({ preventScroll: true });
  };
  const fail = err => announce(err.message, true);
  const signal = ctx.signal;

  main.addEventListener('click', event => {
    const t = event.target.closest('[data-action]');
    if (!t) return;
    const { action, value } = t.dataset;
    if (action === 'study-date') selectDay(value, t.dataset.focus);
    else if (action === 'study-month') {
      calendarMonth = moveMonth(calendarMonth, Number(value));
      render();
      main.querySelector(`[data-action="study-month"][data-value="${value}"]`)?.focus({ preventScroll: true });
    } else if (action === 'study-jump') jumpToStudySection(value);
    else if (action === 'study-mood' && MOODS.some(([id]) => id === value)) {
      const current = journal.get(selectedDay)?.mood || '';
      api('PUT', '/journal', { studentId: user.userId, date: selectedDay, mood: current === value ? '' : value })
        .then(r => {
          keep(r);
          if (!ctx.alive()) return;
          render();
          main.querySelector(`[data-action="study-mood"][data-value="${value}"]`)?.focus({ preventScroll: true });
        }).catch(fail);
    }
  }, { signal });

  main.addEventListener('change', event => {
    const box = event.target.closest('[data-study-task]');
    if (!box) return;
    const index = Number(box.dataset.studyTask);
    api('PUT', '/journal/goals', { studentId: user.userId, date: selectedDay, index, done: box.checked })
      .then(r => {
        keep(r);
        if (!ctx.alive()) return;
        render();
        main.querySelector(`[data-study-task="${index}"]`)?.focus({ preventScroll: true });
      }).catch(err => { box.checked = !box.checked; fail(err); });
  }, { signal });

  main.addEventListener('input', event => {
    if (event.target.id === 'journal-entry') journalDrafts.set(selectedDay, event.target.value);
    if (event.target.name === 'focus') main.querySelector('#focus-val').textContent = event.target.value;
  }, { signal });

  main.addEventListener('keydown', event => {
    const step = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 }[event.key];
    if (step && event.target.matches('.calendar-day')) {
      event.preventDefault();
      selectDay(moveDay(event.target.dataset.value, step));
    }
  }, { signal });

  main.addEventListener('submit', event => {
    const form = event.target;
    event.preventDefault();
    const get = name => String(new FormData(form).get(name) || '').trim();
    const button = form.querySelector('button[type="submit"], button:not([type])');
    if (form.id === 'journal-form') {
      const day = selectedDay;
      busy(button, () => api('PUT', '/journal', { studentId: user.userId, date: day, text: get('entry') })
        .then(r => {
          journalDrafts.delete(day);
          keep(r);
          if (!ctx.alive()) return;
          render();
          main.querySelector('#journal-form button')?.focus({ preventScroll: true });
          announce('Journal saved.');
        }).catch(fail));
    } else if (form.id === 'study-goal-form') {
      const text = get('goal');
      if (!text) return;
      busy(button, () => api('POST', '/journal/goals', { studentId: user.userId, date: selectedDay, text })
        .then(r => {
          keep(r);
          if (!ctx.alive()) return;
          render();
          main.querySelector('#study-goal-form input')?.focus({ preventScroll: true });
        }).catch(fail), '');
    } else if (form.id === 'log-form') {
      busy(button, () => api('POST', '/study-logs', {
        studentId: user.userId, course: get('course'), topic: get('topic'), minutes: Number(get('minutes')), focus: Number(get('focus')),
      }).then(() => { announce('Study session saved. Your streak is safe for today!'); rerender(true); }).catch(fail));
    }
  }, { signal });
}

// ------------------------------------------------------------------ quiz library
async function viewQuizzes(ctx) {
  const courses = (await api('GET', '/courses' + qs({ studentId: user.userId }))).courses;
  if (!courses.length) {
    paint(ctx, `${pageTitle('Pick a quiz.', 'Choose a topic and start playing.')}
      <section class="arcade-board">${emptyState('book', 'Add your courses first. Quizzes are grouped by course and topic.', link('settings', 'Add a course', 'plus', 'primary'))}</section>`);
    return;
  }
  const banks = await Promise.all(courses.map(c => api('GET', '/questions' + qs({ userId: user.userId, course: c.code })).then(r => r.questions)));
  const topics = [];
  courses.forEach((c, ci) => {
    const groups = {};
    banks[ci].forEach(q => {
      const key = q.topic.toLowerCase();
      const g = groups[key] || (groups[key] = { course: c.code, topic: q.topic, count: 0, EASY: 0, MEDIUM: 0, HARD: 0, personal: 0 });
      g.count++; g[q.difficulty] = (g[q.difficulty] || 0) + 1;
      if (q.source === 'PERSONAL') g.personal++;
    });
    Object.values(groups).forEach(g => {
      // A topic appears under every level it has questions for; the card shows the range.
      const present = ['EASY', 'MEDIUM', 'HARD'].filter(lvl => g[lvl] > 0);
      g.levelLabel = present.length > 1
        ? difficultyLabel(present[0]) + '–' + difficultyLabel(present[present.length - 1])
        : difficultyLabel(present[0] || 'EASY');
      topics.push(g);
    });
  });
  const filters = [['all', 'All quizzes'], ['EASY', 'Beginner'], ['MEDIUM', 'Intermediate'], ['HARD', 'Advanced'], ['saved', 'My quizzes']];
  let filter = 'all';
  const tones = ['', 'blue', 'green'];
  const cards = () => topics.filter(t => filter === 'all' || (filter === 'saved' ? t.personal > 0 : t[filter] > 0)).map((t, i) => `
    <a class="quiz-card ${tones[i % 3]}" href="#/${playHref(t.course, t.topic, { count: Math.min(5, t.count) })}" aria-label="Start ${esc(t.topic)}">
      ${quizCover(t.topic)}
      <div class="quiz-card-info">
        <div><h3>${esc(t.topic)}</h3><p>${esc(t.levelLabel)} · ${Math.min(5, t.count)} questions · ${esc(t.course)}</p></div>
        <span class="quiz-play">${icon('play', 18)}</span>
      </div>
    </a>`).join('');
  const board = () => {
    const html = cards();
    return html ? '<div class="quiz-grid">' + html + '</div>' : emptyState('files', 'Your saved quizzes will appear here.', link('notes', 'Create a quiz', 'plus', 'primary'));
  };
  if (!paint(ctx, `
    ${pageTitle('Pick a quiz.', 'Choose a topic and start playing.', link('notes', 'Create a quiz', 'plus'))}
    <section class="arcade-board" aria-label="Quiz library">
      <div class="filter-bar" role="group" aria-label="Filter quizzes">
        ${filters.map(([value, label]) => `<button type="button" class="filter-chip" data-filter="${value}" aria-pressed="${value === filter}">${label}</button>`).join('')}
      </div>
      <div id="quiz-board">${board()}</div>
    </section>
    ${courses.map((c, ci) => `
      <section class="panel demo-callout"><span class="stat-icon">${icon('play')}</span>
        <div><h2>${esc(c.name || c.code)}</h2><p>A mixed adaptive round across all ${banks[ci].length} questions in ${esc(c.code)}${c.examDate ? ' · exam on ' + esc(c.examDate) : ''}.</p></div>
        <div class="callout-actions">${banks[ci].length ? link(playHref(c.code, '', { count: Math.min(5, banks[ci].length) }), 'Play mixed', 'play') : ''}
          <button class="button button-outline" type="button" data-exam="${esc(c.code)}" ${banks[ci].length ? '' : 'disabled'}>${icon('clock', 17)} Exam simulator</button></div>
      </section>
      <form class="panel exam-form form-stack" data-exam-form="${esc(c.code)}" hidden>
        <div class="panel-heading"><h2>Exam simulator · ${esc(c.code)}</h2></div>
        <p class="muted small">A timed paper mixing easy, medium and hard questions. You see your results when you submit or the time runs out.</p>
        <div class="form-row">
          <label>Topic<select name="topic"><option value="">Whole course</option>${topics.filter(t => t.course === c.code).map(t => `<option>${esc(t.topic)}</option>`).join('')}</select></label>
          <label>Questions<input type="number" name="count" min="1" max="${Math.max(1, Math.min(50, banks[ci].length))}" value="${Math.min(10, banks[ci].length)}"></label>
          <label>Minutes<input type="number" name="minutes" min="1" max="300" value="15"></label>
        </div>
        <button class="button button-primary">${icon('clock', 17)} Start exam</button>
      </form>`).join('')}`)) return;
  main.addEventListener('click', event => {
    const chip = event.target.closest('[data-filter]');
    if (chip) {
      filter = chip.dataset.filter;
      main.querySelectorAll('[data-filter]').forEach(b => b.setAttribute('aria-pressed', String(b === chip)));
      main.querySelector('#quiz-board').innerHTML = board();
      return;
    }
    const exam = event.target.closest('[data-exam]');
    if (exam) {
      const form = main.querySelector(`[data-exam-form="${exam.dataset.exam}"]`);
      form.hidden = !form.hidden;
      if (!form.hidden) form.querySelector('select').focus({ preventScroll: true });
    }
  }, { signal: ctx.signal });
  main.addEventListener('submit', event => {
    const form = event.target.closest('[data-exam-form]');
    if (!form) return;
    event.preventDefault();
    location.hash = '#/' + playHref(form.dataset.examForm, form.elements.topic.value, {
      count: form.elements.count.value, mode: 'EXAM', minutes: form.elements.minutes.value,
    });
  }, { signal: ctx.signal });
}

async function startQuiz(course, topic, count, mode = 'PRACTICE', minutes = 15) {
  const r = await api('POST', '/quiz/start', { studentId: user.userId, course, topic: topic || '', count: Number(count) || 5, mode, minutes: Number(minutes) || 15 });
  return r.session.sessionId;
}

async function viewPlay(ctx) {
  paint(ctx, '<div class="loading-state"><span class="spinner"></span></div>');
  const q = ctx.query;
  try {
    const id = await startQuiz(q.get('course'), q.get('topic'), q.get('count') || 5, q.get('mode') || 'PRACTICE', q.get('minutes') || 15);
    if (ctx.alive()) location.replace('#/quiz/' + id);
  } catch (err) {
    paint(ctx, `${pageTitle('Quiz unavailable', err.message)}${link('quizzes', 'Go to quizzes')}`);
  }
}

// ------------------------------------------------------------------ quiz player
const confidenceLevels = [[1, 'Not sure'], [2, 'Somewhat sure'], [3, 'Very sure']];

async function viewQuiz(ctx, sessionId) {
  if (sessionId === 'demo') { await startDemo(ctx); return; }
  let session = (await api('GET', '/quiz/session' + qs({ studentId: user.userId, sessionId }))).session;
  if (session.finished) { location.replace('#/results/' + sessionId); return; }
  const exam = session.mode === 'EXAM';
  const deadline = exam ? Date.now() + session.secondsLeft * 1000 : 0;
  let current = null, chosen = '', confidence = 0, feedback = null, aiHtml = '';

  const answerSelected = () => Boolean(String(chosen).trim());

  function render() {
    const q = current;
    const step = Math.min(session.answered + (feedback ? 0 : 1), session.plannedCount);
    const done = Math.round(step / session.plannedCount * 100);
    const right = feedback ? ((feedback.correctAnswer || '').match(/^([A-F])\)/) || [])[1] : '';
    const options = q.options && q.options.length ? `
      <div class="answer-list" role="group" aria-label="Answer options">
        ${q.options.map((option, index) => {
          const letter = String.fromCharCode(65 + index);
          const className = feedback && letter === right ? 'correct' : feedback && letter === chosen ? 'incorrect' : letter === chosen ? 'selected' : '';
          return `<button type="button" data-action="choose-answer" data-value="${letter}" class="answer ${className}" aria-pressed="${chosen === letter}" aria-label="Option ${letter}: ${esc(option)}" ${feedback ? 'disabled' : ''}><span>${letter}</span>${esc(option)}${feedback && letter === right ? icon('check', 19) : ''}</button>`;
        }).join('')}
      </div>` : `<label>Your answer<input id="short-answer" aria-label="Your answer" autocomplete="off" value="${esc(chosen)}" ${feedback ? 'disabled' : ''}></label>`;
    const fb = feedback ? `
      <div class="answer-feedback ${feedback.correct ? 'is-correct' : 'is-incorrect'}" role="status">
        <strong>${icon(feedback.correct ? 'check' : 'info', 18)} ${feedback.correct ? 'Correct · +' + Math.round(feedback.earned) + ' points' : 'Worth reviewing'}</strong>
        ${feedback.correct ? '' : `<p><strong>Correct answer:</strong> ${esc(feedback.correctAnswer)}</p>`}
        ${feedback.explanation ? `<p>${esc(feedback.explanation)}</p>` : ''}
        <span class="pill neutral">${esc(feedback.insight)}</span>
        ${aiHtml}
      </div>` : `
      <div class="confidence-block"><p>How confident are you?</p><div role="group" aria-label="Answer confidence">${confidenceLevels.map(([value, label]) =>
        `<button type="button" class="pill ${value === confidence ? 'purple active' : 'neutral'}" data-action="confidence" data-value="${value}" aria-pressed="${value === confidence}">${label}</button>`).join('')}</div></div>`;
    const left = feedback
      ? (feedback.correct || aiHtml ? '<span></span>' : `<button type="button" class="button button-outline" data-action="explain" data-busy="Asking the tutor…">${icon('sparkles', 17)} Ask the AI tutor</button>`)
      : '<span></span>';
    const label = feedback ? (session.finished ? 'View results' : 'Next question') : (exam ? 'Save answer' : 'Check answer');
    paint(ctx, `
      <div class="quiz-flow">
        <a href="#/quizzes" class="back-link">${icon('layers', 16)} Quiz library</a>
        <div class="page-title"><div><h1>${esc(session.topic || session.course)}</h1><p>${exam ? 'Exam simulator · results at the end' : 'Adaptive practice'}</p></div></div>
        <div class="quiz-progress"><span>Question ${step} of ${session.plannedCount}</span>${exam ? `<span class="timer" id="timer">${icon('clock', 15)} --:--</span>` : `<span>${done}%</span>`}</div>
        <div class="meter quiz-meter" role="progressbar" aria-label="Quiz progress" aria-valuenow="${step}" aria-valuemax="${session.plannedCount}"><span style="--amount:${done}%"></span></div>
        <section class="panel question-panel">
          <div class="question-meta"><span class="pill purple">${esc(q.topic)}</span><span class="pill neutral">${esc(difficultyLabel(q.difficulty))}</span><span class="pill neutral">${esc(typeLabel(q.type))}</span>${q.aiGenerated ? `<span class="pill oat" title="${esc(q.label || '')}">AI practice question</span>` : ''}</div>
          <h2>${esc(q.prompt)}</h2>
          ${options}
          ${fb}
          <div class="quiz-controls">
            ${left}
            <button type="button" class="button button-primary" id="submit-answer" data-action="${feedback ? 'next-question' : 'submit-answer'}" data-busy="${feedback ? 'Loading…' : 'Checking…'}" ${!feedback && !answerSelected() ? 'disabled' : ''}>${label}</button>
          </div>
        </section>
        <div class="quiz-footer"><span class="muted small">${esc(session.sessionId)} · ${esc(session.course)}</span>
          <button type="button" class="button button-text" data-action="end-quiz">${exam ? 'Submit exam now' : 'End quiz'}</button></div>
      </div>`);
    if (exam) tick();
  }

  function tick() {
    const el = main.querySelector('#timer');
    const left = Math.max(0, Math.round((deadline - Date.now()) / 1000));
    if (el) el.innerHTML = icon('clock', 15) + ` ${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}`;
    if (left <= 0) finish('Time is up. Your exam has been submitted.');
  }

  let finishing = false;
  async function finish(message) {
    if (finishing || !ctx.alive()) return;
    finishing = true;
    try { await api('POST', '/quiz/finish', { studentId: user.userId, sessionId }); } catch { /* already finished */ }
    if (message) announce(message);
    if (ctx.alive()) location.hash = '#/results/' + sessionId;
  }

  async function loadNext() {
    const r = await api('GET', '/quiz/next' + qs({ studentId: user.userId, sessionId }));
    if (r.session) session = r.session;
    if (!r.question || r.finished) { await finish(session.answered ? '' : 'No questions were available.'); return; }
    current = r.question; chosen = ''; confidence = 0; feedback = null; aiHtml = '';
    render();
    if (ctx.alive()) sound.setScene('focus');   // answering has started (practice and exam)
    const h2 = main.querySelector('.question-panel h2');
    if (h2) { h2.setAttribute('tabindex', '-1'); h2.focus({ preventScroll: true }); }
  }

  async function checkAnswer(button) {
    if (!answerSelected() || feedback) return;
    if (!confidence) { announce('Choose how confident you are. It helps spot guesses and misconceptions.', true); return; }
    await busy(button, async () => {
      try {
        const r = await api('POST', '/quiz/submit', { studentId: user.userId, questionId: current.questionId, answer: chosen, confidence, sessionId });
        if (r.session) session = r.session;
        if (exam) {
          announce('Answer saved.');
          if (session.finished) await finish(); else await loadNext();
          return;
        }
        feedback = r;
        render();
        // Once, when the confirmed result is on screen. Exams return above, so their results stay silent.
        if (ctx.alive() && main.querySelector('.answer-feedback')) {
          if (r.correct) sound.correct(); else sound.wrong();
        }
        const box = main.querySelector('.answer-feedback');
        if (box) { box.setAttribute('tabindex', '-1'); box.focus({ preventScroll: true }); }
      } catch (err) {
        announce(err.message, true);
        if (/time is up/i.test(err.message)) finish();
      }
    });
  }

  main.addEventListener('click', event => {
    const trigger = event.target.closest('[data-action]');
    if (!trigger) return;
    const action = trigger.dataset.action;
    if (action === 'choose-answer' && !feedback) {
      chosen = trigger.dataset.value;
      for (const answer of main.querySelectorAll('.answer')) {
        const selected = answer === trigger;
        answer.classList.toggle('selected', selected);
        answer.setAttribute('aria-pressed', String(selected));
      }
      main.querySelector('#submit-answer').disabled = false;
    }
    if (action === 'confidence' && !feedback) {
      confidence = Number(trigger.dataset.value);
      for (const button of main.querySelectorAll('[data-action="confidence"]')) {
        const selected = button === trigger;
        button.classList.toggle('purple', selected);
        button.classList.toggle('neutral', !selected);
        button.classList.toggle('active', selected);
        button.setAttribute('aria-pressed', String(selected));
      }
    }
    if (action === 'submit-answer') checkAnswer(trigger);
    if (action === 'next-question') busy(trigger, () => (session.finished ? finish() : loadNext()).catch(err => announce(err.message, true)));
    if (action === 'explain') {
      busy(trigger, async () => {
        try {
          const r = await api('POST', '/ai/explain', { studentId: user.userId, questionId: current.questionId, answer: chosen, confidence });
          aiHtml = aiAnswer(r);
          render();
        } catch (err) { announce(err.message, true); }
      });
    }
    if (action === 'end-quiz') {
      if (confirm(exam ? 'Submit your exam now? Unanswered questions count as not attempted.' : 'End this quiz and see your results?')) finish();
    }
  }, { signal: ctx.signal });
  main.addEventListener('input', event => {
    if (event.target.id === 'short-answer') {
      chosen = event.target.value;
      main.querySelector('#submit-answer').disabled = !answerSelected();
    }
  }, { signal: ctx.signal });
  main.addEventListener('keydown', event => {
    if (event.key === 'Enter' && event.target.id === 'short-answer') checkAnswer(main.querySelector('#submit-answer'));
  }, { signal: ctx.signal });

  if (exam) {
    const timer = setInterval(tick, 1000);
    ctx.signal.addEventListener('abort', () => clearInterval(timer));
  }
  await loadNext();
}

async function startDemo(ctx) {
  paint(ctx, '<div class="loading-state"><span class="spinner"></span></div>');
  try {
    if (!user) {
      const r = await api('POST', '/login', { userId: 'S001' });
      setUser(r.user);
      announce('Signed in as the demo student, ' + r.user.name + '.');
    }
    if (!isStudent()) { location.replace('#/' + homeRoute()); return; }
    const courses = (await api('GET', '/courses' + qs({ studentId: user.userId }))).courses;
    if (!courses.length) { location.replace('#/quizzes'); return; }
    const id = await startQuiz(courses[0].code, '', 5);
    if (ctx.alive()) location.replace('#/quiz/' + id);
  } catch (err) {
    paint(ctx, `${pageTitle('Demo unavailable', err.message)}${link('login', 'Log in')}`);
  }
}

// ------------------------------------------------------------------ results
async function viewResults(ctx, sessionId) {
  const r = await api('GET', '/quiz/session' + qs({ studentId: user.userId, sessionId }));
  const s = r.session;
  if (!s.finished) { location.replace('#/quiz/' + sessionId); return; }
  const answers = r.answers || [];
  const firstMiss = answers.find(a => !a.correct);
  const nextTopic = (firstMiss && firstMiss.topic) || s.topic || '';
  const score = Math.round(s.scorePercent || 0);
  paint(ctx, `
    <div class="quiz-flow">
      <a href="#/quizzes" class="back-link">${icon('layers', 16)} Quiz library</a>
      ${pageTitle(s.mode === 'EXAM' ? 'Exam complete' : 'Practice complete', `${s.topic || s.course} · ${s.sessionId}`)}
      <section class="panel result-summary">
        <div class="score-ring" style="--score:${score}%"><div><strong>${score}%</strong><span>${s.answered ? `${Math.round(s.earned)} of ${Math.round(s.maximum)} points` : 'No answers'}</span></div></div>
        <div><span class="eyebrow">${icon('sparkles', 15)} Learning insight</span>
          <h2>${firstMiss ? 'Here’s what to review next.' : s.answered ? 'A strong session.' : 'No answers recorded.'}</h2>
          <p>${firstMiss ? esc(firstMiss.explanation || 'Review: ' + firstMiss.prompt) : s.answered ? 'You answered every question correctly. Keep building mastery with your next practice.' : 'Start a new round to practise this topic.'}</p>
          <p class="muted small">${s.answered ? `${s.correct} of ${s.answered} answer${s.answered === 1 ? '' : 's'} correct` : 'No questions were answered'}${s.answered < s.plannedCount ? ` · ${s.plannedCount - s.answered} not answered` : ''} · score is weighted by question points</p>
          <div class="form-actions">${link('coach', 'See diagnosis', 'arrow-right', 'primary')}${link(playHref(s.course, nextTopic), 'Practise ' + (nextTopic || s.course))}</div>
        </div>
      </section>
      <section class="panel results-review"><div class="panel-heading"><h2>Answer review</h2></div>
        ${answers.length ? answers.map((a, index) => `<details><summary><span class="result-status ${a.correct ? 'passed' : 'missed'}">${icon(a.correct ? 'check' : 'x', 15)}</span>${index + 1}. ${esc(a.prompt)}</summary>
          <p><strong>Correct answer:</strong> ${esc(a.correctAnswer)}</p>
          <p>You answered ${esc(a.answer)} · ${esc(a.confidence)} → ${esc(a.insight)}</p>
          ${a.explanation ? `<p>${esc(a.explanation)}</p>` : ''}</details>`).join('') : '<p class="muted small">No answers were recorded.</p>'}
      </section>
    </div>`);
}

// ------------------------------------------------------------------ notes → quiz
const SAMPLE_NOTES = `Arrays in Java

An array stores many values of the same type in one variable. The first index is 0 and the last index is length - 1. Reading or writing outside this range throws an ArrayIndexOutOfBoundsException at run time, so loops that walk an array must use i < array.length.

Loops

A for loop has three parts: initialisation, condition and update. The condition is checked before every iteration, so a for loop can run zero times. A do-while loop checks its condition after the body, so it always runs at least once, which is useful for menus.

Selection

The == operator compares two primitive values such as int. For Strings, use equals() to compare their text, because == compares references. An if-else chain checks its conditions from top to bottom and runs only the first branch that is true.`;

let upload = { title: '', text: '', file: '', course: '', topic: '', type: 'MCQ', count: '5', difficulty: 'MEDIUM' };

async function viewNotes(ctx) {
  const student = isStudent();
  const courses = student ? (await api('GET', '/courses' + qs({ studentId: user.userId }))).courses : [];
  const selected = (field, value) => (String(upload[field]) === String(value) ? ' selected' : '');
  const courseField = student
    ? `<select name="course" required>${courses.map(c => `<option value="${esc(c.code)}"${selected('course', c.code)}>${esc(c.code)} — ${esc(c.name)}</option>`).join('') || '<option value="">Add a course in Settings first</option>'}</select>`
    : `<input name="course" placeholder="e.g. WIX1002" maxlength="20" value="${esc(upload.course)}" required>`;
  if (!paint(ctx, `
    ${pageTitle('My Notes', 'Turn lecture material into a quiz you can preview, edit, and practise.')}
    <div class="panel-grid notes-layout">
      <section class="panel">
        <div class="panel-heading"><h2>Add lecture notes</h2><button class="button button-text" data-action="sample-notes" type="button">Use sample notes</button></div>
        <form id="note-form" class="form-stack" novalidate>
          <label class="upload-zone" id="upload-zone">
            <span class="stat-icon">${icon('upload')}</span>
            <strong id="upload-label">${esc(upload.file || 'Choose or drop a file')}</strong>
            <span>PDF (up to 10 MB) or plain text (.txt or .md). The first 20,000 characters are used.</span>
            <input type="file" id="note-file" accept=".txt,.md,text/plain,.pdf,application/pdf" aria-label="Upload lecture notes">
          </label>
          <div class="form-row two">
            <label>Title<input name="title" placeholder="e.g. Introduction to Java" maxlength="120" value="${esc(upload.title)}" required></label>
            <label>Course${courseField}</label>
          </div>
          <label>Lecture notes <span class="muted small" id="char-count">${upload.text.length} / 20000</span><textarea name="text" placeholder="Paste notes or upload a file to get started…" rows="8" maxlength="20000" required>${esc(upload.text)}</textarea></label>
          <label>Topic <span class="muted small">(optional — the AI picks one from the notes if blank)</span><input name="topic" placeholder="e.g. Arrays" maxlength="60" value="${esc(upload.topic)}"></label>
          <div class="form-row">
            <label>Question type<select name="type"><option value="MCQ"${selected('type', 'MCQ')}>Multiple choice</option><option value="TF"${selected('type', 'TF')}>True or false</option><option value="SHORT"${selected('type', 'SHORT')}>Short answer</option><option value="MIXED"${selected('type', 'MIXED')}>Mixed</option></select></label>
            <label>Difficulty<select name="difficulty">${[['EASY', 'Beginner'], ['MEDIUM', 'Intermediate'], ['HARD', 'Advanced']].map(([v, l]) => `<option value="${v}"${selected('difficulty', v)}>${l}</option>`).join('')}</select></label>
            <label>Questions<select name="count">${[3, 5, 8, 10].map(n => `<option${selected('count', n)}>${n}</option>`).join('')}</select></label>
          </div>
          <div class="form-actions">
            <button class="button button-primary" id="generate-button" data-busy="Generating…">${icon('sparkles', 17)} Generate quiz</button>
            <button class="button button-outline" type="button" data-action="save-note" data-busy="Saving…">Save note only</button>
            <button class="button button-text" type="button" data-action="generate-unsaved" data-busy="Generating…" title="Uses the notes and topic above without saving them">Generate without saving</button>
          </div>
          <p id="note-status" class="muted small" role="status"></p>
        </form>
      </section>
      <section class="panel">
        <div class="panel-heading"><h2>Saved notes</h2></div>
        <div id="saved-notes"><div class="loading-state"><span class="spinner"></span></div></div>
      </section>
    </div>`)) return;

  const form = main.querySelector('#note-form');
  const status = message => { const el = main.querySelector('#note-status'); if (el) el.textContent = message; };
  const counter = () => { main.querySelector('#char-count').textContent = `${form.elements.text.value.length} / 20000`; };

  async function loadSaved() {
    const notes = (await api('GET', '/notes' + qs({ userId: user.userId }))).notes;
    const details = await Promise.all(notes.map(n => api('GET', '/notes/coverage' + qs({ userId: user.userId, noteId: n.noteId })).then(r => r.note).catch(() => n)));
    if (!ctx.alive()) return;
    main.querySelector('#saved-notes').innerHTML = details.length ? details.map(n => `
      <div class="activity-row"><span class="activity-icon">${icon('files', 16)}</span>
        <div><strong>${esc(n.title)}</strong><p>${esc(n.noteId)} · ${esc(n.course)} · ${n.coveredSections || 0}/${n.sections} sections covered</p>
          <div class="meter note-meter" aria-hidden="true"><span style="--amount:${Math.round(n.coveragePercent || 0)}%"></span></div></div>
        <div class="row-actions">
          <button class="icon-button" type="button" data-generate="${esc(n.noteId)}" aria-label="Generate a quiz from ${esc(n.title)}" title="Generate quiz">${icon('sparkles', 16)}</button>
          <button class="icon-button" type="button" data-coverage="${esc(n.noteId)}" aria-label="Show coverage for ${esc(n.title)}" aria-expanded="false" title="Coverage">${icon('chevron-right', 17)}</button>
          <button class="icon-button" type="button" data-delete-note="${esc(n.noteId)}" aria-label="Delete ${esc(n.title)}" title="Delete">${icon('trash', 16)}</button>
        </div>
      </div>
      <div class="coverage-list" id="cov-${esc(n.noteId)}" hidden>${(n.coverage || []).map(s =>
        `<div><span class="pill ${s.covered ? 'mint' : 'neutral'}">${esc(s.section)}</span><span>${esc(s.headline)}</span><span class="count">${s.questions} q</span></div>`).join('') || '<div class="muted">No sections found.</div>'}</div>`).join('')
      : emptyState('files', 'Save your first lecture notes to generate a quiz and track which sections it covers.');
  }

  async function generate(noteId, course) {
    const settings = { type: form.elements.type.value, difficulty: form.elements.difficulty.value, count: Number(form.elements.count.value) };
    status('Generating questions from ' + noteId + '…');
    try {
      const r = await api('POST', '/ai/generate-from-note', { userId: user.userId, noteId, topic: form.elements.topic.value.trim(), ...settings });
      draft = { ...r, noteId, course: course || (r.drafts[0] && r.drafts[0].course) || '' };
      location.hash = '#/preview';
    } catch (err) {
      status(err.aiOffline
        ? `Your note ${noteId} is saved. Quiz generation needs the AI: add your API key to config.txt, restart the server, then press Generate on the saved note. (${err.message})`
        : err.message);
    }
  }

  // One-off generation: nothing is stored until the student saves questions on the preview page.
  async function generateUnsaved() {
    const f = Object.fromEntries(new FormData(form));
    const course = String(f.course || '').trim();
    const topic = String(f.topic || '').trim();
    const notes = String(f.text || '').trim();
    if (!course || (!notes && !topic)) { status('Choose a course and add some notes or a topic to continue.'); return; }
    status('Generating questions (the notes are not saved)…');
    try {
      const r = await api('POST', '/ai/generate-quiz', {
        userId: user.userId, course, topic, notes, difficulty: f.difficulty, type: f.type, count: Number(f.count),
      });
      draft = { ...r, noteId: '', course };
      location.hash = '#/preview';
    } catch (err) {
      status(err.aiOffline
        ? `Quiz generation needs the AI: add your API key to config.txt and restart the server. Nothing was saved. (${err.message})`
        : err.message);
    }
  }

  async function saveNote() {
    const f = Object.fromEntries(new FormData(form));
    if (!f.title.trim() || !f.text.trim() || !String(f.course || '').trim()) {
      status('Add a title, a course and some notes to continue.');
      return null;
    }
    const r = await api('POST', '/notes', { userId: user.userId, course: f.course, title: f.title, content: f.text });
    upload = { ...upload, title: '', text: '', file: '' };
    announce(`Saved ${r.note.noteId} (${r.note.sections} section${r.note.sections === 1 ? '' : 's'}).`);
    await loadSaved();
    return r.note;
  }

  function useImportedText(file, text, message) {
    upload = { ...upload, text: text.slice(0, 20000), file: file.name, title: form.elements.title.value || file.name.replace(/\.[^.]+$/, '').slice(0, 120) };
    form.elements.text.value = upload.text;
    form.elements.title.value = upload.title;
    main.querySelector('#upload-label').textContent = file.name;
    counter();
    status(message);
  }

  // The Java server reads the PDF and sends back its text; nothing is saved until you press Save or Generate.
  async function importPdf(file) {
    if (file.size > 10 * 1024 * 1024) { status('Choose a PDF up to 10 MB.'); return; }
    const zone = main.querySelector('#upload-zone');
    zone.classList.add('busy');
    main.querySelector('#upload-label').textContent = `Reading ${file.name}…`;
    status('Reading the PDF…');
    try {
      let res;
      try {
        res = await fetch(API_BASE + '/notes/extract-pdf' + qs({ userId: user.userId }), {
          method: 'POST', headers: authHeaders({ 'Content-Type': 'application/pdf' }), body: file,
        });
      } catch {
        throw new Error(`Can't reach the SmartQuiz server at ${API_BASE}. Start it with --server, then reload.`);
      }
      const data = await readReply(res, '/notes/extract-pdf');
      if (!ctx.alive()) return;
      useImportedText(file, data.text, `Read ${data.pages} page${data.pages === 1 ? '' : 's'} from ${file.name}`
        + (data.truncated ? ' (cut to the first 20,000 characters)' : '') + '. Check the text before generating a quiz.');
    } catch (err) {
      if (!ctx.alive()) return;
      main.querySelector('#upload-label').textContent = upload.file || 'Choose or drop a file';
      status(err.message);
    } finally {
      zone.classList.remove('busy');
    }
  }

  function importFile(file) {
    if (!file) return;
    if (/\.pdf$/i.test(file.name) || file.type === 'application/pdf') { importPdf(file); return; }
    if (!/\.(txt|md)$/i.test(file.name) && !file.type.startsWith('text/')) { status('Choose a PDF, .txt or .md file.'); return; }
    if (file.size > 400000) { status('Choose a text file up to 20,000 characters.'); return; }
    const reader = new FileReader();
    reader.onload = () => useImportedText(file, String(reader.result), 'Notes loaded. Review the text before generating a quiz.');
    reader.readAsText(file);
  }

  const signal = ctx.signal;
  form.addEventListener('input', event => {
    if (event.target.name in upload) upload[event.target.name] = event.target.value;
    if (event.target.name === 'text') counter();
  });
  form.addEventListener('change', event => {
    if (event.target.id === 'note-file') { importFile(event.target.files[0]); event.target.value = ''; }
    else if (event.target.name in upload) upload[event.target.name] = event.target.value;
  });
  const zone = main.querySelector('#upload-zone');
  zone.addEventListener('dragover', event => { event.preventDefault(); zone.classList.add('dragging'); });
  zone.addEventListener('dragleave', event => { if (!zone.contains(event.relatedTarget)) zone.classList.remove('dragging'); });
  zone.addEventListener('drop', event => { event.preventDefault(); zone.classList.remove('dragging'); importFile(event.dataTransfer.files[0]); });
  form.addEventListener('submit', event => {
    event.preventDefault();
    busy(form.querySelector('#generate-button'), async () => {
      try {
        const note = await saveNote();
        if (note) await generate(note.noteId, note.course);
      } catch (err) { status(err.message); }
    });
  });
  main.addEventListener('click', event => {
    const t = event.target.closest('[data-action],[data-generate],[data-coverage],[data-delete-note]');
    if (!t) return;
    if (t.dataset.action === 'sample-notes') {
      upload = { ...upload, title: 'Week 4 — Arrays, loops and selection', text: SAMPLE_NOTES, file: '' };
      form.elements.title.value = upload.title;
      form.elements.text.value = upload.text;
      counter();
      form.elements.title.focus({ preventScroll: true });
    } else if (t.dataset.action === 'save-note') {
      busy(t, () => saveNote().catch(err => status(err.message)));
    } else if (t.dataset.action === 'generate-unsaved') {
      busy(t, generateUnsaved);
    } else if (t.dataset.generate) {
      busy(t, () => generate(t.dataset.generate), '');
    } else if (t.dataset.coverage) {
      const box = main.querySelector('#cov-' + t.dataset.coverage);
      box.hidden = !box.hidden;
      t.setAttribute('aria-expanded', String(!box.hidden));
    } else if (t.dataset.deleteNote && confirm('Delete this note? Questions you already saved from it are kept.')) {
      api('DELETE', '/notes' + qs({ userId: user.userId, noteId: t.dataset.deleteNote }))
        .then(() => { announce('Note deleted.'); loadSaved(); }).catch(err => announce(err.message, true));
    }
  }, { signal });

  await loadSaved();
}

// ------------------------------------------------------------------ preview generated questions
async function viewPreview(ctx) {
  if (!draft || !draft.drafts || !draft.drafts.length) {
    paint(ctx, `${pageTitle('Quiz preview', draft ? 'The AI returned no usable questions. Try again or change the settings.' : 'Generate a quiz from lecture notes to review it here.')}${link('notes', 'Go to My Notes')}`);
    return;
  }
  const ind = draft.coverageIndicator || { details: [] };
  const headline = ref => ((ind.details || []).find(d => d.section === ref) || {}).headline || '';
  const topic = draft.drafts[0].topic || '';
  const isTrue = value => /^(a|true|t)$/i.test(String(value).trim());
  if (!paint(ctx, `
    ${pageTitle('Review your quiz', 'Check each answer against the source. Save the quiz when it’s ready.')}
    <form id="preview-form" class="form-stack">
      <div class="panel"><label>Quiz topic<input name="quiz-topic" value="${esc(topic)}" maxlength="60" required></label>
        <p class="muted small coverage">${ind.covered || 0} of ${ind.sections || 0} lecture sections covered (${pct(ind.percent)}) · ${esc(draft.disclaimer || '')}</p>
        ${draft.summary ? `<p class="muted small coverage"><strong>Summary:</strong> ${esc(draft.summary)}</p>` : ''}
      </div>
      ${draft.drafts.map((q, index) => `
        <section class="panel preview-question" data-index="${index}">
          <div class="panel-heading"><h2>Question ${index + 1}</h2>
            <div class="row-actions"><span class="pill purple">${esc(difficultyLabel(q.difficulty))}</span><span class="pill neutral">${esc(typeLabel(q.type))}</span>
              <button class="icon-button" type="button" data-remove="${index}" aria-label="Remove question ${index + 1}">${icon('x', 16)}</button></div></div>
          <label>Prompt<textarea name="prompt-${index}" rows="2" required>${esc(q.prompt)}</textarea></label>
          ${q.type === 'SHORT'
            ? `<label>Expected answer (separate accepted answers with ;)<input name="answer-${index}" required value="${esc(q.answer)}"></label>`
            : q.type === 'TF'
              ? `<div class="preview-options">${['True', 'False'].map((option, optionIndex) => `<div class="preview-option"><input type="radio" name="answer-${index}" aria-label="Mark ${option} correct" value="${option.toLowerCase()}" required ${isTrue(q.answer) === (optionIndex === 0) ? 'checked' : ''}><input value="${option}" aria-label="Option ${option}" readonly></div>`).join('')}</div>`
              : `<div class="preview-options">${q.options.map((option, optionIndex) => {
                  const letter = String.fromCharCode(65 + optionIndex);
                  return `<div class="preview-option"><input type="radio" name="answer-${index}" aria-label="Mark option ${letter} correct" value="${letter}" required ${String(q.answer).trim().toUpperCase().startsWith(letter) ? 'checked' : ''}><input name="option-${index}-${optionIndex}" aria-label="Option ${letter}" value="${esc(option)}" required></div>`;
                }).join('')}</div>`}
          <label>Explanation<textarea name="explanation-${index}" rows="2">${esc(q.explanation)}</textarea></label>
          <details><summary>View source statement</summary><p>${q.sourceRef ? `From ${esc(q.sourceRef)}${headline(q.sourceRef) ? ' — ' + esc(headline(q.sourceRef)) : ''} ${draft.noteId ? `of note ${esc(draft.noteId)}` : 'of the pasted notes (not saved)'}` : draft.noteId ? 'No matching section in the note.' : 'Generated without a saved note, so there is no section to link.'}</p></details>
        </section>`).join('')}
      <div class="form-actions">${link('notes', 'Back to notes')}<button class="button button-outline" type="button" data-action="discard">Discard</button><button class="button button-primary" data-busy="Saving…">${isStudent() ? 'Save and practise' : 'Save to course bank'}</button></div>
    </form>`)) return;

  const form = main.querySelector('#preview-form');
  const collect = () => {
    const fields = new FormData(form);
    const get = name => String(fields.get(name) || '').trim();
    const quizTopic = get('quiz-topic');
    draft.drafts.forEach((q, index) => {
      q.topic = quizTopic || q.topic;
      q.prompt = get('prompt-' + index);
      q.explanation = get('explanation-' + index);
      if (q.type === 'MCQ') q.options = q.options.map((_, i) => get(`option-${index}-${i}`));
      q.answer = get('answer-' + index) || q.answer;
    });
    return quizTopic;
  };
  main.addEventListener('click', event => {
    const remove = event.target.closest('[data-remove]');
    if (remove) { collect(); draft.drafts.splice(Number(remove.dataset.remove), 1); rerender(true); }
    if (event.target.closest('[data-action="discard"]')) { draft = null; location.hash = '#/notes'; }
  }, { signal: ctx.signal });
  form.addEventListener('submit', event => {
    event.preventDefault();
    const quizTopic = collect();
    if (draft.drafts.some(q => !q.prompt || !q.answer || (q.type === 'MCQ' && q.options.some(o => !o)))) { announce('Fill in each prompt and answer.', true); return; }
    busy(form.querySelector('.button-primary'), async () => {
      const failed = [];
      let saved = 0;
      for (const q of draft.drafts) {
        try {
          await api('POST', '/questions', {
            userId: user.userId, course: q.course, topic: q.topic, prompt: q.prompt, points: q.points, difficulty: q.difficulty,
            type: q.type === 'TF' ? 'TF' : '', options: q.type === 'MCQ' ? q.options : [], answer: q.answer,
            // Without a saved note there is nothing for a section reference to point at.
            explanation: q.explanation, aiGenerated: true, sourceRef: (q.noteId || draft.noteId) ? q.sourceRef : '', noteId: q.noteId || draft.noteId || '',
          });
          saved++;
        } catch (err) { failed.push(q); announce(err.message, true); }
      }
      if (failed.length) { draft.drafts = failed; rerender(true); return; }
      const course = draft.course || (draft.drafts[0] && draft.drafts[0].course);
      draft = null;
      announce(`Saved ${saved} question${saved === 1 ? '' : 's'} to ${isStudent() ? 'your library' : 'the course bank'}.`);
      location.hash = isStudent() ? '#/' + playHref(course, quizTopic, { count: Math.min(10, saved) }) : '#/bank';
    });
  });
}

// ------------------------------------------------------------------ AI Learning Coach
async function viewCoach(ctx) {
  const [d, patterns, mistakes] = await Promise.all([
    api('GET', '/dashboard' + qs({ studentId: user.userId })),
    api('GET', '/misconceptions' + qs({ studentId: user.userId })),
    api('GET', '/mistakes' + qs({ studentId: user.userId, limit: 20 })),
  ]);
  const weak = d.weakTopics[0];
  const ns = d.nextStep || {};
  const top = patterns.patterns.find(p => !p.fixed) || patterns.patterns[0];
  const commonWrong = top && top.commonWrongAnswer
    ? (/^[a-f]$/i.test(top.commonWrongAnswer) ? top.commonWrongAnswer.toUpperCase() : top.commonWrongAnswer) : '';
  const chatLog = () => `<li><strong>Coach</strong><p>What would you like to practise? Ask about a topic, a recent mistake, or your next study session.</p></li>
    ${coachMessages.map(m => `<li${m.user ? ' class="coach-user"' : ''}><strong>${m.user ? 'You' : 'Coach'}</strong><p>${m.pending ? '<span class="spinner" aria-hidden="true"></span> Thinking…' : esc(m.text)}</p>${!m.user && !m.pending && m.fromAI === false ? '<small class="muted">Built-in help · AI offline</small>' : ''}</li>`).join('')}`;
  if (!paint(ctx, `
    ${studioHeader('coach', 'AI Learning Coach', 'Review mistakes and find the next skill to practise.')}
    <div class="studio-grid coach-grid">
      <section class="panel coach-chat" aria-labelledby="coach-chat-title">
        <div class="panel-heading"><h2 id="coach-chat-title">Coach chat</h2>${icon('sparkles', 22)}</div>
        <p class="muted small">${aiConfigured ? 'Uses the AI tutor and your own quiz results.' : 'AI offline: answers come from built-in help based on your own quiz results.'}</p>
        <ol class="coach-log" aria-label="Coach conversation" aria-live="polite">${chatLog()}</ol>
        <div class="coach-prompts">${['Review a mistake', 'Make a study plan'].map(prompt => `<button type="button" class="filter-chip" data-action="coach-prompt" data-value="${prompt}">${prompt}</button>`).join('')}</div>
        <form id="coach-form" class="goal-form"><input name="question" aria-label="Ask the coach" maxlength="280" placeholder="Ask a study question" required><button type="submit" class="button button-primary">Send</button></form>
      </section>
      <div class="studio-col coach-left">
        <section class="panel practice-card"><div class="panel-heading"><h2>Learning recommendations</h2></div>
          <h3>${weak ? 'Practise ' + esc(weak.topic.toLowerCase()) : 'Keep practising'}</h3>
          <p>${weak ? `${esc(weak.course)} · ${weak.correct}/${weak.attempts} correct · ${esc(weak.status)}.` : esc(ns.text || 'Answer a few questions and SmartQuiz will flag topics that need work.')}</p>
          ${weak ? link(playHref(weak.course, weak.topic), 'Practise ' + weak.topic, 'play', 'primary') : ns.course ? link(playHref(ns.course, ns.topic || ''), 'Start practice', 'play', 'primary') : link('quizzes', 'Find a quiz', 'play', 'primary')}
          <button class="button button-outline" type="button" data-action="recommend" data-busy="Thinking…">${icon('sparkles', 17)} What should I study next?</button>
          <div id="rec-box"></div></section>
        <section class="panel"><div class="panel-heading"><h2>Knowledge map</h2></div>
          ${d.knowledgeMap.length ? masteryList(d.knowledgeMap) : '<p class="muted study-empty">Answer a few questions to build your knowledge map.</p>'}</section>
      </div>
      <div class="studio-col coach-right">
        <section class="panel practice-card"><div class="panel-heading"><h2>${top ? 'Possible misconception' : 'Concept to review'}</h2></div>
          <h3>${esc(top ? top.topic : 'All clear')}</h3>
          <p>${top ? `${esc(top.diagnosis)}${commonWrong ? `${/[.!?]$/.test(top.diagnosis || '') ? '' : '.'} Most common wrong answer: “${esc(commonWrong)}”.` : ''}` : 'No repeated or confident mistakes found. Nice work!'}</p>
          <small class="muted">${top ? `${esc(top.course)} · ${esc(top.questionId)} · wrong ${top.wrongCount}× · ${top.confidentWrong} while very confident${patterns.patterns.length > 1 ? ' · ' + patterns.patterns.length + ' patterns found' : ''}` : 'Based on your quiz answers'}</small>
          ${patterns.patterns.length ? `<button class="button button-outline" type="button" data-action="analyse" data-busy="Analysing…">${icon('sparkles', 17)} Ask the AI to analyse</button><div id="mis-box"></div>` : ''}
        </section>
        <section class="panel practice-card"><div class="panel-heading"><h2>Study suggestions</h2></div>
          <p>Capture a difficult concept from your notes or record what you want to try next.</p>
          ${link('notes', 'Work with notes', 'files')}${link('dashboard', 'Open journal', 'notebook')}${link('progress', 'View progress', 'chart')}</section>
      </div>
    </div>
    <section class="panel spaced results-review"><div class="panel-heading"><h2>Mistake notebook</h2><span class="pill neutral">${mistakes.mistakes.length} to review</span></div>
      ${mistakes.mistakes.length ? mistakes.mistakes.map(m => `<details><summary><span class="result-status missed">${icon('x', 15)}</span>${esc(m.prompt)}</summary>
          <p>You said <strong>${esc(m.answer)}</strong> · correct: <strong>${esc(m.correctAnswer)}</strong> · ${esc(m.insight)} · ${esc(m.date)}</p>
          ${m.explanation ? `<p>${esc(m.explanation)}</p>` : ''}
          <div class="spaced"><button class="button button-outline" type="button" data-explain="${esc(m.attemptId)}" data-busy="Asking…">${icon('sparkles', 17)} Explain my mistake</button></div>
          <div id="ex-${esc(m.attemptId)}"></div></details>`).join('')
        : emptyState('check', 'No mistakes yet. When you miss a question it will appear here so you can review it.')}
    </section>`)) return;

  const log = main.querySelector('.coach-log');
  const form = main.querySelector('#coach-form');
  const showLog = () => {
    if (!ctx.alive()) return;
    log.innerHTML = chatLog();
    log.scrollTop = log.scrollHeight;
  };
  async function ask(question) {
    if (!question) return;
    const reply = { pending: true };
    coachMessages = [...coachMessages, { user: true, text: question }, reply].slice(-12);
    showLog();
    form.querySelector('button').disabled = true;
    try {
      const r = await api('POST', '/ai/coach', { studentId: user.userId, question });
      Object.assign(reply, { pending: false, text: r.text, fromAI: r.fromAI });
    } catch (err) {
      Object.assign(reply, { pending: false, text: err.message, fromAI: false });
    }
    showLog();
    if (!ctx.alive()) return;
    form.querySelector('button').disabled = false;
    const dock = document.querySelector('#arcade-dock');
    if (form.getBoundingClientRect().bottom > dock.getBoundingClientRect().top - 8) form.scrollIntoView({ block: 'end', behavior: 'instant' });
    form.querySelector('input').focus({ preventScroll: true });
  }
  form.addEventListener('submit', event => {
    event.preventDefault();
    const input = form.querySelector('input');
    const question = input.value.trim();
    input.value = '';
    ask(question);
  });
  showLog();
  main.addEventListener('click', event => {
    const t = event.target.closest('[data-action],[data-explain]');
    if (!t) return;
    if (t.dataset.action === 'coach-prompt') {
      ask(t.dataset.value);
    } else if (t.dataset.action === 'recommend') {
      busy(t, () => api('POST', '/ai/recommend-topics', { studentId: user.userId }).then(r => { main.querySelector('#rec-box').innerHTML = aiAnswer(r); }).catch(err => announce(err.message, true)));
    } else if (t.dataset.action === 'analyse') {
      busy(t, () => api('POST', '/ai/misconceptions', { studentId: user.userId }).then(r => { main.querySelector('#mis-box').innerHTML = aiAnswer(r); }).catch(err => announce(err.message, true)));
    } else if (t.dataset.explain) {
      const m = mistakes.mistakes.find(x => x.attemptId === t.dataset.explain);
      busy(t, () => api('POST', '/ai/explain', { studentId: user.userId, questionId: m.questionId, answer: m.answer, confidence: confidenceNumber(m.confidence) })
        .then(r => { main.querySelector('#ex-' + CSS.escape(m.attemptId)).innerHTML = aiAnswer(r); t.remove(); }).catch(err => announce(err.message, true)));
    }
  }, { signal: ctx.signal });
}

// ------------------------------------------------------------------ My Progress
function trendChart(days, period) {
  const buckets = studyBuckets(days, period, dayKey());
  const { points, path } = trendSegments(buckets);
  const rangeLabel = { daily: 'Last 7 days', weekly: 'Last 6 weeks', monthly: 'Last 6 months' }[period];
  return `<section class="panel trend-card" aria-labelledby="trend-title">
    <div class="panel-heading"><h2 id="trend-title">Accuracy over time</h2></div>
    <div class="trend-controls"><div class="trend-tabs" role="group" aria-label="Trend time range">
      ${STUDY_PERIODS.map(([id, label]) => `<button type="button" class="filter-chip" data-action="study-period" data-value="${id}" aria-pressed="${period === id}">${label}</button>`).join('')}
    </div><span class="muted small">${rangeLabel}</span></div>
    ${points.length ? `<div class="trend-graph">
      <div class="trend-scale" aria-hidden="true">${[100, 75, 50, 25, 0].map(score => `<span style="--y:${95 - score * 0.9}%">${score}%</span>`).join('')}</div>
      <div class="trend-plot" role="group" aria-label="Recorded quiz accuracy">
        <svg viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
          ${[5, 27.5, 50, 72.5, 95].map(y => `<line x1="0" x2="100" y1="${y}" y2="${y}"/>`).join('')}
          <path class="trend-line" d="${path}"/>
        </svg>
        ${points.map(point => {
          const date = period === 'daily' ? shortDate(point.start) : period === 'monthly'
            ? formatDay(point.start, { month: 'long', year: 'numeric' }) : `Week of ${shortDate(point.start)}`;
          const detail = `${point.accuracy}% accuracy · ${point.answered} ${point.answered === 1 ? 'answer' : 'answers'} · ${point.quizzes} ${point.quizzes === 1 ? 'quiz' : 'quizzes'}`;
          return `<button type="button" class="trend-point${point.index === 0 ? ' point-left' : ''}${point.index === buckets.length - 1 ? ' point-right' : ''}" style="--x:${point.x}%;--y:${point.y}%" data-action="trend-point" aria-label="${date}, ${detail}" aria-pressed="false"><span class="trend-tip" aria-hidden="true"><strong>${date}</strong>${detail}</span></button>`;
        }).join('')}
        <div class="trend-labels" aria-hidden="true">${buckets.map((bucket, index) => `<span style="--x:${5 + index * 90 / (buckets.length - 1)}%">${bucket.label}</span>`).join('')}</div>
      </div>
    </div><p class="muted small trend-note">Each point is the share of correct answers in that period.</p>` : `<div class="trend-empty">${icon('chart', 25)}<p>No answers in this range.</p></div>`}
  </section>`;
}

async function viewProgress(ctx) {
  const [d, study] = await Promise.all([
    api('GET', '/dashboard' + qs({ studentId: user.userId })),
    loadStudyDays(),
  ]);
  let minutes = 0;
  for (const v of study.days.values()) minutes += v.minutes;
  const cards = [
    ['target', pct(d.attempts ? d.accuracy : -1), 'Overall accuracy'],
    ['layers', d.quizzesCompleted, 'Quizzes completed'],
    ['flame', `${d.streakDays} ${d.streakDays === 1 ? 'day' : 'days'}`, d.activeToday ? 'Practice streak · done today' : 'Practice streak'],
    ['clock', timeLabel(minutes), 'Study time'],
  ];
  let report = '';
  const render = () => paint(ctx, `
    ${studioHeader('progress', 'My Progress', 'Follow your learning from one practice session to the next.', link('quizzes', 'Keep practising', 'play', 'primary'))}
    <div class="stat-grid studio-stats">${cards.map(([glyph, value, label]) => `<article class="stat-card"><span class="stat-icon">${icon(glyph)}</span><div><strong>${esc(value)}</strong><p>${esc(label)}</p></div></article>`).join('')}</div>
    <div class="studio-grid progress-grid">
      <div class="studio-col">${trendChart(study.days, progressPeriod)}
        <section class="panel"><div class="panel-heading"><h2>Learning timeline</h2></div>
          ${study.sessions.length ? activityRows(study.sessions.slice(0, 12)) : '<p class="muted study-empty">Completed quizzes will appear here.</p>'}</section>
      </div>
      <section class="panel"><div class="panel-heading"><h2>Topic mastery</h2></div><p class="muted small">Accuracy across your recorded answers, before and now.</p>
        ${masteryLegend()}
        ${d.knowledgeMap.length ? masteryList(d.knowledgeMap, true) : '<p class="muted study-empty">Answer a few questions to build your knowledge map.</p>'}</section>
    </div>
    <section class="panel spaced"><div class="panel-heading"><h2>Performance report</h2>
      <button class="button button-outline" type="button" data-action="report" data-busy="Generating…">${icon('files', 17)} Generate report</button></div>
      <div id="report-box">${report ? `<pre class="report">${esc(report)}</pre><div class="spaced"><button class="button button-outline" type="button" data-action="download-report">${icon('download', 17)} Download report.txt</button></div>` : ''}</div></section>`);
  if (!render()) return;
  main.addEventListener('click', event => {
    const t = event.target.closest('[data-action]');
    if (!t) return;
    const action = t.dataset.action;
    if (action === 'study-period' && STUDY_PERIODS.some(([id]) => id === t.dataset.value)) {
      progressPeriod = t.dataset.value;
      render();
      main.querySelector('.trend-tabs [aria-pressed="true"]')?.focus({ preventScroll: true });
    } else if (action === 'trend-point') {
      const pressed = t.getAttribute('aria-pressed') === 'true';
      for (const point of main.querySelectorAll('.trend-point')) point.setAttribute('aria-pressed', String(!pressed && point === t));
    } else if (action === 'report') {
      busy(t, async () => {
        try {
          report = (await api('GET', '/report' + qs({ studentId: user.userId }))).report;
          if (ctx.alive()) render();
        } catch (err) { announce(err.message, true); }
      });
    } else if (action === 'download-report') {
      download(`SmartQuiz-report-${user.userId}.txt`, report);
    }
  }, { signal: ctx.signal });
}

// ------------------------------------------------------------------ Study Sparks
async function viewSparks(ctx) {
  const [f, b, d] = await Promise.all([
    api('GET', '/friends' + qs({ studentId: user.userId })),
    api('GET', '/study-buddies' + qs({ studentId: user.userId, limit: 5 })),
    api('GET', '/dashboard' + qs({ studentId: user.userId })),
  ]);
  const best = f.friends[0];
  const check = (done, who) => `<span class="pill ${done ? 'mint' : 'neutral'}">${icon(done ? 'check' : 'clock', 14)} ${esc(who)} · ${done ? 'Complete' : 'Pending'}</span>`;
  const spark = best ? `
    <section class="panel spark-panel">
      <span class="eyebrow amber-pill">${icon('flame', 15)} Shared streak</span>
      <div class="spark-pair"><span class="avatar">${letterOf(user.name)}</span><span class="streak-emblem">${icon('flame', 31)}</span><span class="avatar peach">${letterOf(best.name)}</span></div>
      <h2><strong>${best.sharedStreak}</strong> day streak with ${esc(firstName(best.name))}</h2>
      <p>${esc(best.message)}</p>
      <div class="spark-checks">${check(best.youActiveToday, 'You')}${check(best.friendActiveToday, firstName(best.name))}</div>
      <p class="muted small">Longest together: ${best.longestSharedStreak} day${best.longestSharedStreak === 1 ? '' : 's'}${best.daysToNextMilestone > 0 ? ` · next milestone in ${best.daysToNextMilestone} day${best.daysToNextMilestone === 1 ? '' : 's'}` : ''}${best.milestones.length ? ' · ' + best.milestones.map(esc).join(', ') : ''}</p>
      ${best.youActiveToday ? link('achievements', 'See milestones', 'arrow-right', 'primary') : link('quizzes', 'Find a quiz', 'arrow-right', 'primary')}
    </section>` : `
    <section class="panel spark-panel">
      <span class="eyebrow amber-pill">${icon('flame', 15)} Shared streak</span>
      <div class="spark-pair"><span class="avatar">${letterOf(user.name)}</span><span class="streak-emblem">${icon('flame', 31)}</span><span class="avatar peach">+</span></div>
      <h2>Start a spark</h2>
      <p>Add a study partner. On every day you both complete a quiz or log study time, your shared streak grows.</p>
      <div class="spark-checks"><span class="pill ${d.activeToday ? 'mint' : 'neutral'}">${icon(d.activeToday ? 'check' : 'clock', 14)} Your streak · ${d.streakDays} day${d.streakDays === 1 ? '' : 's'}</span></div>
      ${link('quizzes', 'Find a quiz', 'arrow-right', 'primary')}
    </section>`;
  if (!paint(ctx, `
    ${pageTitle('Study Sparks', 'A little practice each day goes further when you do it together.')}
    <div class="panel-grid">
      ${spark}
      <section class="panel">
        <div class="panel-heading"><h2>Study partners</h2></div>
        ${f.friends.map(p => `<div class="activity-row"><span class="avatar peach">${letterOf(p.name)}</span>
            <div><strong>${esc(p.name)}</strong><p>@${esc(p.friendId)} · ${p.sharedStreak}-day spark · since ${esc(p.since)}</p></div>
            <div class="row-actions"><span class="pill ${p.friendActiveToday ? 'mint' : 'neutral'}">${p.friendActiveToday ? 'Active' : 'Not yet today'}</span>
              <button class="icon-button" type="button" data-remove-friend="${esc(p.friendId)}" aria-label="Remove ${esc(p.name)}">${icon('x', 15)}</button></div></div>`).join('')}
        ${f.incoming.map(r => `<div class="activity-row"><span class="avatar">${letterOf(r.name)}</span>
            <div><strong>${esc(r.name)}</strong><p>@${esc(r.studentId)} wants to study with you</p></div>
            <div class="row-actions"><button class="button button-primary" type="button" data-accept="${esc(r.requestId)}" style="min-height:34px;padding:5px 11px">Accept</button>
              <button class="button button-outline" type="button" data-decline="${esc(r.requestId)}" style="min-height:34px;padding:5px 11px">Decline</button></div></div>`).join('')}
        ${f.outgoing.map(r => `<div class="activity-row"><span class="avatar">${letterOf(r.name)}</span>
            <div><strong>${esc(r.name)}</strong><p>Request sent ${esc(r.date)} · waiting for a reply</p></div><span class="pill neutral">Pending</span></div>`).join('')}
        ${!f.friends.length && !f.incoming.length && !f.outgoing.length ? '<p class="muted small">No partners yet.</p>' : ''}
        <form id="friend-form" class="form-stack spaced">
          <label>Add a partner<input name="username" placeholder="User ID or matric number" required maxlength="40"></label>
          <button class="button button-outline" data-busy="Sending…">${icon('plus', 17)} Add partner</button>
        </form>
      </section>
    </div>
    <section class="panel spaced">
      <div class="panel-heading"><h2>Suggested study buddies</h2></div>
      <p class="muted small">Classmates in your courses who are strong where you need practice, and the other way round.</p>
      ${b.buddies.map(s => `<div class="activity-row"><span class="avatar">${letterOf(s.name)}</span>
          <div><strong>${esc(s.name)}</strong><p>@${esc(s.studentId)} · shares ${esc(s.sharedCourses)}${s.theyCanHelpWith ? ' · strong in ' + esc(s.theyCanHelpWith) : ''}${s.youCanHelpWith ? ' · you can help with ' + esc(s.youCanHelpWith) : ''}</p></div>
          ${s.alreadyFriend ? '<span class="pill mint">Partner</span>' : `<button class="button button-outline" type="button" data-add="${esc(s.studentId)}" style="min-height:34px;padding:5px 11px">${icon('plus', 15)} Add</button>`}</div>`).join('')
        || emptyState('people', 'No matches yet. Add your courses and answer some questions so we can find classmates for you.')}
    </section>`)) return;
  const request = (friend, button) => busy(button, async () => {
    try {
      const r = await api('POST', '/friends/request', { studentId: user.userId, friend });
      announce(r.request.status === 'ACCEPTED' ? 'You are now study partners!' : 'Request sent.');
      rerender(true);
    } catch (err) { announce(err.message, true); }
  });
  main.querySelector('#friend-form').addEventListener('submit', event => {
    event.preventDefault();
    const name = event.target.elements.username.value.trim();
    if (name) request(name, event.target.querySelector('button'));
  });
  main.addEventListener('click', event => {
    const t = event.target.closest('[data-accept],[data-decline],[data-remove-friend],[data-add]');
    if (!t) return;
    if (t.dataset.add) request(t.dataset.add, t);
    else if (t.dataset.removeFriend) {
      if (confirm('Remove this study partner? Your shared streak will end.')) {
        api('DELETE', '/friends' + qs({ studentId: user.userId, friendId: t.dataset.removeFriend }))
          .then(() => { announce('Partner removed.'); rerender(true); }).catch(err => announce(err.message, true));
      }
    } else {
      const accept = Boolean(t.dataset.accept);
      busy(t, () => api('POST', '/friends/respond', { studentId: user.userId, requestId: t.dataset.accept || t.dataset.decline, accept })
        .then(() => { announce(accept ? 'Accepted. Your spark starts when you both study today.' : 'Request declined.'); rerender(true); })
        .catch(err => announce(err.message, true)));
    }
  }, { signal: ctx.signal });
}

// ------------------------------------------------------------------ achievements
const BADGES = {
  FIRST_STEP: ['book', 'violet'], PRACTICE_50: ['target', 'green'], QUIZ_FINISHER: ['check', 'blue'], TOPIC_MASTER: ['trophy', 'amber'],
  IMPROVER: ['chart', 'green'], MISCONCEPTION_FIXED: ['sparkles', 'violet'], STREAK_3: ['flame', 'amber'], STREAK_7: ['flame', 'amber'],
  STREAK_30: ['flame', 'amber'], FOCUSED_300: ['clock', 'blue'], SPARK_STARTER: ['people', 'green'], SPARK_7: ['flame', 'amber'], HELPER: ['message', 'blue'],
};
async function viewAchievements(ctx) {
  const list = (await api('GET', '/achievements' + qs({ studentId: user.userId }))).achievements;
  const unlocked = list.filter(a => a.unlocked).length;
  paint(ctx, `
    ${pageTitle('Achievements', 'Celebrate your progress, from the first quiz to a shared study streak.', `<span class="pill mint">${unlocked} of ${list.length} unlocked</span>`)}
    <div class="achievement-grid">${list.map(a => {
      const [glyph, color] = BADGES[a.id] || ['medal', 'violet'];
      const amount = Math.min(100, Math.round(a.progress * 100 / Math.max(1, a.target)));
      return `<article class="panel badge-card ${color}"><span class="stat-icon">${icon(glyph, 25)}</span><h2>${esc(a.title)}</h2><p>${esc(a.description)}</p>
        <div class="meter" aria-hidden="true"><span style="--amount:${amount}%"></span></div>
        <span class="pill ${a.unlocked ? 'mint' : 'neutral'}">${a.unlocked ? 'Unlocked' : `In progress · ${Math.min(a.progress, a.target)}/${a.target}`}</span></article>`;
    }).join('')}</div>`);
}

// ------------------------------------------------------------------ discussion forum
async function forumCourses() {
  if (isStudent()) return (await api('GET', '/courses' + qs({ studentId: user.userId }))).courses.map(c => c.code);
  const list = (await api('GET', '/questions' + qs({ userId: user.userId }))).questions;
  return Array.from(new Set(list.map(q => q.course))).sort();
}

async function viewDiscussion(ctx) {
  const courses = await forumCourses();
  const course = (ctx.query.get('course') || courses[0] || '').toUpperCase();
  const openId = ctx.query.get('open') || '';
  if (!course) {
    paint(ctx, `${pageTitle('Discussion Forum', 'Ask a study question or add an explanation to a thread.')}
      <section class="panel">${emptyState('message', 'Add a course first to join its forum.', link('settings', 'Add a course', 'plus', 'primary'))}</section>`);
    return;
  }
  const threads = (await api('GET', '/forum/threads' + qs({ userId: user.userId, course }))).threads;
  const choices = courses.includes(course) ? courses : [course, ...courses];
  if (!paint(ctx, `
    ${pageTitle('Discussion Forum', 'Ask a study question or add an explanation to a thread. Helpful answers earn points.')}
    <div class="panel-grid notes-layout">
      <section class="panel discussion-list">
        <div class="panel-heading"><h2>Questions</h2>
          <label class="sr-course" style="min-width:140px"><select id="course-pick" aria-label="Course">${choices.map(c => `<option ${c === course ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select></label></div>
        ${threads.length ? threads.map(t => `<details data-thread="${esc(t.threadId)}" ${t.threadId === openId ? 'open' : ''}><summary><span>${esc(t.title)}</span>
            <span class="pill neutral">${t.replyCount} ${t.replyCount === 1 ? 'reply' : 'replies'}</span>${t.bounty ? `<span class="pill oat">${t.bounty} pts</span>` : ''}${t.answered ? `<span class="pill mint">${icon('check', 14)} Answered</span>` : ''}</summary>
          <div class="thread-content"><p class="muted small">Loading…</p></div>
        </details>`).join('') : emptyState('message', 'No questions yet. Be the first to ask!')}
      </section>
      <section class="panel"><div class="panel-heading"><h2>Ask a question</h2></div>
        <form id="discussion-form" class="form-stack">
          <label>Question<input name="title" maxlength="120" required placeholder="What are you working through?"></label>
          <label>Details<textarea name="body" rows="4" maxlength="2000" required placeholder="Add what you tried and where you got stuck."></textarea></label>
          <div class="form-row two"><label>Course<select name="course">${choices.map(c => `<option ${c === course ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select></label>
            <label>Bounty (0–50)<input type="number" name="bounty" min="0" max="50" value="0"></label></div>
          <p class="muted small">The answer you mark as helpful earns your bounty, or 10 points if you set none.</p>
          <button class="button button-primary" data-busy="Posting…">Post question</button>
        </form>
      </section>
    </div>`)) return;

  const same = (a, b2) => String(a).toUpperCase() === String(b2).toUpperCase();
  async function loadThread(details) {
    const threadId = details.dataset.thread;
    const box = details.querySelector('.thread-content');
    try {
      const r = await api('GET', '/forum/thread' + qs({ userId: user.userId, threadId }));
      const t = r.thread;
      const mine = same(t.authorId, user.userId);
      const canDelete = authorId => user.role === 'INSTRUCTOR' || same(authorId, user.userId);
      box.innerHTML = `
        <p class="muted small">${esc(t.authorName)} · ${esc(t.date)} · helpful answer earns ${t.rewardPoints} pts</p>
        <p class="thread-body">${esc(t.body)}</p>
        ${canDelete(t.authorId) ? `<div class="reply-tools"><button class="button button-outline button-danger" type="button" data-delete-post="${esc(t.threadId)}" data-thread-id="${esc(t.threadId)}">${icon('trash', 15)} Delete thread</button></div>` : ''}
        ${r.replies.map(p => `<div class="reply ${p.helpful ? 'helpful' : ''}"><strong>${esc(p.authorName)}</strong> <span class="muted small">· ${esc(p.date)}</span>${p.helpful ? ` <span class="pill mint">${icon('check', 14)} Helpful · +${t.rewardPoints}</span>` : ''}
          <p>${esc(p.body)}</p>
          <div class="reply-tools">${mine && !t.answered && !same(p.authorId, user.userId) ? `<button class="button button-outline" type="button" data-helpful="${esc(p.replyId)}" data-thread-id="${esc(t.threadId)}">${icon('check', 14)} Mark helpful</button>` : ''}
            ${canDelete(p.authorId) && !p.helpful ? `<button class="button button-text button-danger" type="button" data-delete-post="${esc(p.replyId)}" data-thread-id="${esc(t.threadId)}">Delete</button>` : ''}</div></div>`).join('')}
        <form class="form-stack reply-form" data-id="${esc(t.threadId)}"><label>Reply<textarea name="reply" rows="2" maxlength="2000" required></textarea></label><button class="button button-outline" data-busy="Posting…">Post reply ${icon('message', 16)}</button></form>`;
    } catch (err) { box.innerHTML = `<p class="muted small">${esc(err.message)}</p>`; }
  }
  const reopen = threadId => {
    if (location.hash.includes('open=' + threadId)) rerender(true);
    else location.hash = '#/discussion' + qs({ course, open: threadId });
  };

  main.querySelectorAll('details[data-thread]').forEach(details => {
    if (details.open) loadThread(details);
    details.addEventListener('toggle', () => { if (details.open && !details.dataset.loaded) { details.dataset.loaded = '1'; loadThread(details); } });
    if (details.open) details.dataset.loaded = '1';
  });
  main.querySelector('#course-pick').addEventListener('change', event => { location.hash = '#/discussion' + qs({ course: event.target.value }); });
  main.addEventListener('submit', event => {
    const form = event.target;
    event.preventDefault();
    if (form.id === 'discussion-form') {
      const f = Object.fromEntries(new FormData(form));
      busy(form.querySelector('button'), async () => {
        try {
          const r = await api('POST', '/forum/threads', { userId: user.userId, course: f.course, title: f.title, body: f.body, bounty: Number(f.bounty || 0) });
          announce('Question posted.');
          location.hash = '#/discussion' + qs({ course: f.course, open: r.thread.threadId });
        } catch (err) { announce(err.message, true); }
      });
    } else if (form.classList.contains('reply-form')) {
      const text = form.elements.reply.value.trim();
      if (!text) return;
      busy(form.querySelector('button'), () => api('POST', '/forum/replies', { userId: user.userId, threadId: form.dataset.id, body: text })
        .then(() => { announce('Reply posted.'); reopen(form.dataset.id); }).catch(err => announce(err.message, true)));
    }
  }, { signal: ctx.signal });
  main.addEventListener('click', event => {
    const helpful = event.target.closest('[data-helpful]');
    const del = event.target.closest('[data-delete-post]');
    if (helpful && confirm('Mark this answer as helpful? This choice is final and awards the points.')) {
      busy(helpful, () => api('POST', '/forum/helpful', { userId: user.userId, threadId: helpful.dataset.threadId, replyId: helpful.dataset.helpful })
        .then(() => { announce('Marked helpful. Points awarded!'); reopen(helpful.dataset.threadId); }).catch(err => announce(err.message, true)));
    }
    if (del) {
      const isThread = del.dataset.deletePost === del.dataset.threadId;
      if (!confirm(isThread ? 'Delete this thread and all its replies?' : 'Delete this reply?')) return;
      api('DELETE', '/forum/posts' + qs({ userId: user.userId, postId: del.dataset.deletePost }))
        .then(() => {
          announce('Deleted.');
          if (isThread) location.hash = '#/discussion' + qs({ course }); else reopen(del.dataset.threadId);
        }).catch(err => announce(err.message, true));
    }
  }, { signal: ctx.signal });
}

// ------------------------------------------------------------------ settings
async function viewSettings(ctx) {
  const profile = (await api('GET', '/profile' + qs({ userId: user.userId }))).user;
  const courses = isStudent() ? (await api('GET', '/courses' + qs({ studentId: user.userId }))).courses : [];
  if (!paint(ctx, `
    ${studioHeader('settings', 'Settings', 'Manage your SmartQuiz profile, courses and connection.')}
    <div class="studio-grid settings-grid">
      <div class="studio-col">
      <section class="panel"><div class="panel-heading"><h2>Profile</h2></div>
        ${isStudent() ? `<form id="profile-form" class="form-stack">
          <label>Display name<input name="name" value="${esc(profile.name)}" maxlength="80" required></label>
          <div class="form-row two"><label>Matric number<input name="matric" value="${esc(profile.matric)}" maxlength="40"></label>
            <label>Faculty<input name="faculty" value="${esc(profile.faculty)}" maxlength="80"></label></div>
          <label>Programme<input name="programme" value="${esc(profile.programme)}" maxlength="80"></label>
          <div class="form-row two"><label>Year<input type="number" min="1" max="7" name="year" value="${esc(profile.year)}"></label>
            <label>Semester<input type="number" min="1" max="3" name="semester" value="${esc(profile.semester)}"></label></div>
          <button class="button button-primary" data-busy="Saving…">Save profile ${icon('check', 17)}</button>
        </form>` : `<p><strong>${esc(profile.name)}</strong></p><p class="muted">${esc(profile.summary || '')}</p>`}
        <div class="account-session"><span>Signed in as ${esc(user.userId)}</span><button class="button button-outline" type="button" data-action="sign-out">Log out</button></div>
      </section>
      <section class="panel"><div class="panel-heading"><h2>Personal Bio</h2>${icon('notebook', 19)}</div>
        <form id="bio-form" class="form-stack"><label for="learning-bio">Bio or learning motto</label>
          <textarea id="learning-bio" name="bio" rows="5" maxlength="320" placeholder="My goal is to become a better version of myself, one lesson at a time.">${esc(profile.bio || '')}</textarea>
          <p class="muted small">Up to 320 characters.${isStudent() ? ' Your motto appears on your Dashboard.' : ''}</p>
          <button class="button button-primary" data-busy="Saving…">${icon('check', 17)} Save bio</button>
        </form>
      </section>
      </div>
      <div class="studio-col">
      <section class="panel"><div class="panel-heading"><h2>Password &amp; sign-in</h2>${icon('lock', 19)}</div>
        <p class="small">${profile.email ? 'Email: <strong>' + esc(profile.email) + '</strong>' : 'No email on this account.'}
          ${profile.google ? '<span class="pill mint">Google linked</span>' : ''}</p>
        ${profile.hasPassword || profile.google ? `<form id="password-form" class="form-stack spaced">
          ${profile.hasPassword ? '<label>Current password<input name="currentPassword" type="password" autocomplete="current-password" maxlength="72" required></label>' : '<p class="muted small">Add a password to also log in with your user ID (' + esc(user.userId) + ') or email.</p>'}
          <div class="form-row two"><label>New password<input name="newPassword" type="password" minlength="8" maxlength="72" autocomplete="new-password" required></label>
            <label>Confirm<input name="confirm" type="password" minlength="8" maxlength="72" autocomplete="new-password" required></label></div>
          <button class="button button-primary" data-busy="Saving…">${icon('check', 17)} ${profile.hasPassword ? 'Change password' : 'Add password'}</button>
        </form>` : '<p class="muted small spaced">This is a shared demo account, so it has no password. Create your own account to keep your work private.</p>'}
      </section>
      ${isStudent() ? `<section class="panel"><div class="panel-heading"><h2>My courses</h2></div>
        ${courses.map(c => `<div class="activity-row"><span class="activity-icon">${icon('book', 16)}</span>
          <div><strong>${esc(c.code)} — ${esc(c.name)}</strong><p>Semester ${c.semester}${c.examDate ? ' · exam ' + esc(c.examDate) : ''}</p></div>
          <div class="row-actions"><label class="small" style="font-weight:650">Exam <input type="date" data-exam-date="${esc(c.code)}" value="${esc(c.examDate)}" style="min-height:34px;padding:4px 8px"></label>
            <button class="icon-button" type="button" data-remove-course="${esc(c.code)}" aria-label="Remove ${esc(c.code)}">${icon('trash', 16)}</button></div></div>`).join('') || '<p class="muted small">No courses yet.</p>'}
        <form id="course-form" class="form-stack spaced">
          <div class="form-row two"><label>Code<input name="code" placeholder="WIX1002" maxlength="20" required></label>
            <label>Semester<input type="number" name="semester" min="1" max="3" value="1" required></label></div>
          <label>Name<input name="name" placeholder="Fundamentals of Programming" maxlength="80" required></label>
          <label>Exam date (optional)<input type="date" name="examDate"></label>
          <button class="button button-primary" data-busy="Adding…">${icon('plus', 17)} Add course</button>
        </form></section>` : ''}
      <section class="panel"><div class="panel-heading"><h2>Connection</h2></div>
        <p class="small">Server: <strong>${esc(API_BASE)}</strong></p>
        <p class="small" style="margin-top:6px">AI: <span class="pill ${aiConfigured ? 'mint' : 'oat'}">${aiConfigured ? 'Key loaded on the server' : 'Offline · built-in help'}</span></p>
        <p class="muted small" style="margin-top:8px">The API key lives only in config.txt on the computer running the server. It is never sent to or stored by this page.</p>
        <form id="api-form" class="form-stack spaced">
          <label>Server address (only if this page is opened from somewhere else)<input id="api-input" value="${esc(localStorage.getItem('sq.api') || '')}" placeholder="http://localhost:8080/api"></label>
          <div class="form-actions"><button class="button button-outline">Save address</button><button class="button button-text" type="button" data-action="api-reset">Use default</button></div>
        </form>
      </section>
      </div>
    </div>`)) return;
  const pf = main.querySelector('#profile-form');
  if (pf) pf.addEventListener('submit', event => {
    event.preventDefault();
    const f = Object.fromEntries(new FormData(pf));
    busy(pf.querySelector('button'), () => api('POST', '/profile', { userId: user.userId, ...f, year: Number(f.year), semester: Number(f.semester) })
      .then(r => { setUser(r.user); renderShell('settings'); announce('Profile saved.'); }).catch(err => announce(err.message, true)));
  });
  const pw =main.querySelector('#password-form');
  if (pw) pw.addEventListener('submit', event => {
    event.preventDefault();
    const f = Object.fromEntries(new FormData(pw));
    if (f.newPassword !== f.confirm) { announce('The two passwords do not match.', true); return; }
    busy(pw.querySelector('button'), () => api('PUT', '/profile/password', { userId: user.userId, currentPassword: f.currentPassword || '', newPassword: f.newPassword })
      .then(r => { setUser(r.user); announce('Password saved.'); rerender(true); }).catch(err => announce(err.message, true)));
  });
  const bf = main.querySelector('#bio-form');
  bf.addEventListener('submit', event => {
    event.preventDefault();
    busy(bf.querySelector('button'), () => api('PUT', '/profile/bio', { userId: user.userId, bio: bf.elements.bio.value })
      .then(r => { setUser(r.user); announce('Personal bio saved.'); }).catch(err => announce(err.message, true)));
  });
  const cf = main.querySelector('#course-form');
  if (cf) cf.addEventListener('submit', event => {
    event.preventDefault();
    const f = Object.fromEntries(new FormData(cf));
    busy(cf.querySelector('button'), () => api('POST', '/courses', { studentId: user.userId, ...f, semester: Number(f.semester) })
      .then(() => { announce('Course added.'); rerender(true); }).catch(err => announce(err.message, true)));
  });
  main.querySelector('#api-form').addEventListener('submit', event => {
    event.preventDefault();
    const v = main.querySelector('#api-input').value.trim();
    if (v && !/^https?:\/\//.test(v)) { announce('The address must start with http:// or https://', true); return; }
    if (v) localStorage.setItem('sq.api', v); else localStorage.removeItem('sq.api');
    location.reload();
  });
  main.addEventListener('change', event => {
    const input = event.target.closest('[data-exam-date]');
    if (input) api('PUT', '/courses', { studentId: user.userId, code: input.dataset.examDate, examDate: input.value })
      .then(() => announce('Exam date saved.')).catch(err => announce(err.message, true));
  }, { signal: ctx.signal });
  main.addEventListener('click', event => {
    const remove = event.target.closest('[data-remove-course]');
    if (remove && confirm(`Remove ${remove.dataset.removeCourse} from your courses?`)) {
      api('DELETE', '/courses' + qs({ studentId: user.userId, code: remove.dataset.removeCourse }))
        .then(() => { announce('Course removed.'); rerender(true); }).catch(err => announce(err.message, true));
    }
    if (event.target.closest('[data-action="api-reset"]')) { localStorage.removeItem('sq.api'); location.reload(); }
  }, { signal: ctx.signal });
}

// ------------------------------------------------------------------ instructor
async function viewBank(ctx) {
  const course = (ctx.query.get('course') || '').toUpperCase();
  const list = (await api('GET', '/questions' + qs({ userId: user.userId, course }))).questions;
  if (!paint(ctx, `
    ${pageTitle('Question bank', 'Course questions shared with every student.', link('notes', 'Generate from notes', 'sparkles'))}
    <div class="panel-grid notes-layout">
      <section class="panel">
        <div class="panel-heading"><h2>${list.length} question${list.length === 1 ? '' : 's'}</h2>
          <form id="bank-filter" class="inline-form"><label><input name="course" placeholder="Filter by course" value="${esc(course)}" aria-label="Filter by course"></label><button class="button button-outline" style="min-height:41px">Filter</button></form></div>
        ${list.map(q => `<div class="activity-row"><span class="activity-icon">${icon('layers', 16)}</span>
            <div><strong>${esc(q.prompt)}</strong><p>${esc(q.questionId)} · ${esc(q.course)} · ${esc(q.topic)} · ${esc(typeLabel(q.type))} · ${esc(difficultyLabel(q.difficulty))}${q.aiGenerated ? ' · AI' : ''}${q.source === 'PERSONAL' ? ' · personal' : ''} · answer: ${esc(q.correctAnswer || q.answer)}</p></div>
            <div class="row-actions"><button class="icon-button" type="button" data-edit-question="${esc(q.questionId)}" aria-label="Edit ${esc(q.questionId)}">${icon('edit', 16)}</button>
            <button class="icon-button" type="button" data-delete-question="${esc(q.questionId)}" aria-label="Delete ${esc(q.questionId)}">${icon('trash', 16)}</button></div></div>`).join('') || emptyState('layers', 'No questions found.')}
      </section>
      <section class="panel" id="question-panel"><div class="panel-heading"><h2 id="question-form-title">Add a question</h2></div>
        <form id="question-form" class="form-stack">
          <div class="form-row two"><label>Course<input name="course" value="${esc(course)}" maxlength="20" required></label><label>Topic<input name="topic" maxlength="60" required></label></div>
          <label>Question<textarea name="prompt" rows="3" required></textarea></label>
          <div class="form-row"><label>Type<select name="type"><option value="MCQ">Multiple choice</option><option value="TF">True or false</option><option value="SHORT">Short answer</option></select></label>
            <label>Difficulty<select name="difficulty"><option value="EASY">Beginner</option><option value="MEDIUM" selected>Intermediate</option><option value="HARD">Advanced</option></select></label>
            <label>Points<input type="number" name="points" min="1" max="100" value="10"></label></div>
          <label id="options-field">Options (one per line, 2–6)<textarea name="options" rows="4"></textarea></label>
          <label><span id="answer-label">Correct option letter</span><input name="answer" required></label>
          <label>Explanation (optional)<input name="explanation"></label>
          <div class="callout-actions"><button class="button button-primary" id="question-save" data-busy="Saving…">${icon('plus', 17)} Save question</button>
            <button class="button button-outline" type="button" data-action="cancel-edit" hidden>Cancel</button></div>
        </form>
      </section>
    </div>`)) return;
  main.querySelector('#bank-filter').addEventListener('submit', event => {
    event.preventDefault();
    location.hash = '#/bank' + qs({ course: event.target.elements.course.value.trim() });
  });
  const form = main.querySelector('#question-form');
  const syncType = () => {
    const t = form.elements.type.value;
    main.querySelector('#options-field').hidden = t !== 'MCQ';
    main.querySelector('#answer-label').textContent = t === 'MCQ' ? 'Correct option letter' : t === 'TF' ? 'Correct answer (true or false)' : 'Accepted answers (separate with ;)';
  };
  form.elements.type.addEventListener('change', syncType);
  syncType();
  let editingId = '';
  const saveButton = form.querySelector('#question-save');
  const cancelButton = form.querySelector('[data-action="cancel-edit"]');
  const setMode = id => {
    editingId = id;
    main.querySelector('#question-form-title').textContent = id ? `Edit ${id}` : 'Add a question';
    saveButton.innerHTML = id ? `${icon('check', 17)} Save changes` : `${icon('plus', 17)} Save question`;
    cancelButton.hidden = !id;
  };
  const startEdit = q => {
    const el = form.elements;
    el.course.value = q.course; el.topic.value = q.topic; el.prompt.value = q.prompt;
    el.type.value = q.type === 'TF' ? 'TF' : q.type === 'SHORT' ? 'SHORT' : 'MCQ';
    el.difficulty.value = q.difficulty; el.points.value = q.points;
    el.options.value = q.type === 'MCQ' ? (q.options || []).join('\n') : '';
    // True/false keys are stored as A (True) / B (False); show the words instead.
    el.answer.value = q.type === 'TF' ? (String(q.answer).toUpperCase() === 'A' ? 'true' : 'false') : (q.answer || '');
    el.explanation.value = q.explanation || '';
    syncType();
    setMode(q.questionId);
    main.querySelector('#question-panel').scrollIntoView({ behavior: 'smooth', block: 'start' });
    el.prompt.focus({ preventScroll: true });
  };
  cancelButton.addEventListener('click', () => { form.reset(); form.elements.course.value = course; syncType(); setMode(''); });
  form.addEventListener('submit', event => {
    event.preventDefault();
    const f = Object.fromEntries(new FormData(form));
    const options = f.type === 'MCQ' ? f.options.split('\n').map(s => s.trim()).filter(Boolean) : [];
    const body = {
      userId: user.userId, course: f.course, topic: f.topic, prompt: f.prompt, points: Number(f.points), difficulty: f.difficulty,
      type: f.type === 'TF' ? 'TF' : '', options, answer: f.answer, explanation: f.explanation,
    };
    const request = editingId ? api('PUT', '/questions', { ...body, questionId: editingId }) : api('POST', '/questions', body);
    busy(saveButton, () => request
      .then(r => { announce(editingId ? `Updated ${r.question.questionId}.` : `Saved as ${r.question.questionId}.`); rerender(true); })
      .catch(err => announce(err.message, true)));
  });
  main.addEventListener('click', event => {
    const edit = event.target.closest('[data-edit-question]');
    if (edit) {
      const q = list.find(item => item.questionId === edit.dataset.editQuestion);
      if (q) startEdit(q);
      return;
    }
    const del = event.target.closest('[data-delete-question]');
    if (del && confirm(`Delete ${del.dataset.deleteQuestion}?`)) {
      api('DELETE', '/questions' + qs({ userId: user.userId, questionId: del.dataset.deleteQuestion }))
        .then(() => { announce('Deleted.'); rerender(true); }).catch(err => announce(err.message, true));
    }
  }, { signal: ctx.signal });
}

async function viewClass(ctx) {
  const r = await api('GET', '/instructor/report' + qs({ instructorId: user.userId }));
  if (!paint(ctx, `
    ${pageTitle('Class report', 'Most-missed questions and students who may need help.')}
    <section class="panel"><pre class="report">${esc(r.report)}</pre>
      <div class="spaced"><button class="button button-outline" type="button" data-action="download">${icon('download', 17)} Download class_report.txt</button></div></section>`)) return;
  main.addEventListener('click', event => {
    if (event.target.closest('[data-action="download"]')) download('class_report.txt', r.report);
  }, { signal: ctx.signal });
}

// ================================================================== shell: header, tools menu, dock
function toolsMenu() {
  if (!user) return [['login', 'Log in', 'lock'], ['register', 'Create a student account', 'plus']];
  if (user.role === 'INSTRUCTOR') {
    return [['bank', 'Question bank', 'layers'], ['class', 'Class report', 'chart'], ['discussion', 'Discussion Forum', 'message'], ['notes', 'My Notes', 'notebook'], ['settings', 'Settings', 'settings']];
  }
  return [['dashboard', 'Dashboard', 'dashboard'], ['coach', 'AI Learning Coach', 'sparkles'], ['progress', 'My Progress', 'chart'], ['discussion', 'Discussion Forum', 'message'], ['settings', 'Settings', 'settings']];
}

function dockTabs() {
  if (user && user.role === 'INSTRUCTOR') return [['bank', 'Bank', 'layers'], ['notes', 'Notes', 'notebook'], ['discussion', 'Forum', 'message'], ['class', 'Report', 'chart']];
  return [['quizzes', 'Play', 'play'], ['notes', 'Notes', 'notebook'], ['sparks', 'Streaks', 'flame'], ['achievements', 'Badges', 'medal']];
}

function renderDock(route) {
  const active = ['quiz', 'play', 'results'].includes(route) ? 'quizzes' : route === 'preview' ? 'notes' : route;
  dock.innerHTML = dockTabs().map(([id, label, glyph]) => `
    <a href="#/${id}" class="dock-tab" data-tab="${id}" ${id === active ? 'aria-current="page"' : ''}>
      <span class="dock-icon" aria-hidden="true">${icon(glyph, 22)}</span><span>${label}</span>
    </a>`).join('');
}

function renderShell(active) {
  sidebar.innerHTML = `
    <div class="sidebar-top"><h2>Study tools</h2><button type="button" class="icon-button sidebar-close" data-action="close-menu" aria-label="Close menu">${icon('x', 18)}</button></div>
    <nav aria-label="Study tools">${toolsMenu().map(([id, label, glyph]) => `<a href="#/${id}" class="sidebar-link" ${id === active ? 'aria-current="page"' : ''}>${icon(glyph, 18)}<span>${label}</span></a>`).join('')}
      ${user ? `<a href="#/" class="sidebar-link" data-action="sign-out">${icon('logout', 18)}<span>Log out</span></a>` : ''}</nav>
    ${aiConfigured == null ? '' : `<p class="muted small" style="padding:9px 9px 2px">${aiConfigured ? 'AI: key loaded on the server.' : 'AI: offline. Built-in help is used until a key is added to config.txt.'}</p>`}`;
  header.innerHTML = `
    <div class="site-nav wrap">
      ${wordmark()}
      <div class="header-right">
        <button class="button button-outline workspace-menu" type="button" data-action="open-menu" aria-controls="sidebar" aria-expanded="false">${icon('menu', 18)} <span>Tools</span></button>
        ${user ? `<a class="profile-link" href="#/settings" aria-label="Profile settings"><span class="avatar">${letterOf(user.name)}</span><strong>${esc(firstName(user.name))}</strong></a>` : link('login', 'Log in')}
        ${sound.toggleButton()}
        <button type="button" class="icon-button glass-open" popovertarget="glass-options" aria-label="Glass and sound settings" title="Glass and sound settings">${icon('sliders', 19)}</button>
      </div>
    </div>`;
}

function updateLanding() {
  landingLogin.href = user ? '#/settings' : '#/login';
  landingLogin.textContent = user ? 'Account' : 'Log in';
  landingDashboard.href = '#/' + (user ? homeRoute() : 'dashboard');
}

function setToolsMenu(open, focus = false) {
  workspace.classList.toggle('menu-open', open);
  const toggle = header.querySelector('.workspace-menu');
  if (!toggle) return;
  toggle.setAttribute('aria-expanded', String(open));
  if (focus) (open ? sidebar.querySelector('.sidebar-close') : toggle).focus();
}

function signOut() {
  setUser(null);
  if (window.google?.accounts?.id) window.google.accounts.id.disableAutoSelect();
  coachMessages = [];
  journalDrafts.clear();
  selectedDay = dayKey();
  calendarMonth = startOfMonth(selectedDay);
  announce('You’re signed out.');
  location.hash = '#/';
}

// ================================================================== router
const views = {
  login: [viewLogin, { open: true }], register: [viewRegister, { open: true }],
  dashboard: [viewDashboard, { role: 'STUDENT' }], notes: [viewNotes, {}], preview: [viewPreview, {}],
  quizzes: [viewQuizzes, { role: 'STUDENT' }], play: [viewPlay, { role: 'STUDENT' }], quiz: [viewQuiz, { role: 'STUDENT' }],
  results: [viewResults, { role: 'STUDENT' }], coach: [viewCoach, { role: 'STUDENT' }], progress: [viewProgress, { role: 'STUDENT' }],
  sparks: [viewSparks, { role: 'STUDENT' }], achievements: [viewAchievements, { role: 'STUDENT' }],
  discussion: [viewDiscussion, {}], settings: [viewSettings, {}],
  bank: [viewBank, { role: 'INSTRUCTOR' }], class: [viewClass, { role: 'INSTRUCTOR' }],
};
const aliases = { badges: 'achievements', forum: 'discussion' };

function paint(ctx, html) {
  if (!ctx.alive()) return false;
  main.innerHTML = html;
  return true;
}

async function rerender(force = false) {
  const raw = location.hash.startsWith('#/') ? location.hash.slice(2) : '';
  const [path, queryString = ''] = raw.split('?');
  let [pageName = '', argument] = path.split('/');
  pageName = aliases[pageName] || pageName;

  if (controller) controller.abort();
  controller = new AbortController();
  const token = ++renderToken;
  const ctx = { alive: () => token === renderToken, query: new URLSearchParams(queryString), signal: controller.signal };

  if (!pageName) {
    const fromWorkspace = Boolean(lastRoute);
    landing.hidden = false;
    workspace.hidden = true;
    document.body.dataset.view = 'home';
    document.title = 'SmartQuiz — Study at your pace';
    document.querySelector('.skip-link').href = '#main';
    updateLanding();
    renderDock('');
    sound.setScene('calm');
    if (fromWorkspace) {
      scrollTo({ top: 0, behavior: 'instant' });
      document.querySelector('.hero h1').setAttribute('tabindex', '-1');
      document.querySelector('.hero h1').focus({ preventScroll: true });
    }
    lastRoute = '';
    return;
  }
  const entry = views[pageName];
  if (!entry) { location.hash = '#/'; return; }
  const [view, opts] = entry;
  const demo = pageName === 'quiz' && argument === 'demo';
  if (!opts.open && !user && !demo) { location.replace('#/login?next=' + encodeURIComponent(raw)); return; }
  if (opts.role && user && user.role !== opts.role && !demo) { location.replace('#/' + homeRoute()); return; }

  landing.hidden = true;
  workspace.hidden = false;
  document.body.dataset.view = pageName === 'play' ? 'quiz' : pageName;
  document.querySelector('.skip-link').href = '#workspace-main';
  // Normal pages share one piece; the quiz player switches to the focus piece once a question is on screen.
  if (pageName !== 'quiz') sound.setScene('calm');
  const routeChanged = raw !== lastRoute;
  if (routeChanged || force) {
    renderShell(pageName);
    renderDock(pageName);
    workspace.classList.remove('menu-open');
  }
  if (routeChanged) {
    scrollTo({ top: 0, behavior: 'instant' });
    main.innerHTML = '<div class="loading-state"><span class="spinner"></span></div>';
  }
  lastRoute = raw;
  try {
    await view(ctx, argument);
  } catch (err) {
    if (ctx.alive()) {
      if (err.status === 404 && user && !err.network && /user/i.test(err.message)) { setUser(null); location.replace('#/login'); return; }
      main.innerHTML = `${pageTitle('Something went wrong', err.message)}<button class="button button-outline" type="button" onclick="location.reload()">Try again</button>`;
    }
  }
  if (ctx.alive()) {
    document.title = (main.querySelector('h1')?.textContent || 'Workspace') + ' — SmartQuiz';
    if (routeChanged) main.focus({ preventScroll: true });
  }
}

// ================================================================== global events (reference behaviour)
document.addEventListener('click', event => {
  if (event.target.closest('.skip-link')) {
    event.preventDefault();
    const target = workspace.hidden ? document.querySelector('#main') : main;
    target.setAttribute('tabindex', '-1');
    target.focus();
    return;
  }
  const trigger = event.target.closest('[data-action]');
  const menuLink = event.target.closest('.sidebar-link');
  const outsideMenu = !sidebar.contains(event.target) && !trigger?.matches('.workspace-menu');
  if (workspace.classList.contains('menu-open') && (outsideMenu || menuLink)) {
    setToolsMenu(false, menuLink?.hash === location.hash);
  }
  if (!trigger) return;
  const action = trigger.dataset.action;
  if (action === 'open-menu') setToolsMenu(!workspace.classList.contains('menu-open'), true);
  if (action === 'close-menu') setToolsMenu(false, true);
  if (action === 'sign-out') { event.preventDefault(); signOut(); }
});

document.addEventListener('keydown', event => {
  if (event.key === 'Escape' && workspace.classList.contains('menu-open')) setToolsMenu(false, true);
});

// ================================================================== start
async function start() {
  updateLanding();
  paintIcons(landing);
  const glass = document.querySelector('#glass-options');
  if (glass) paintIcons(glass);
  if (sheepTemplate) paintIcons(sheepTemplate.content);
  try {
    const h = await api('GET', '/health');
    aiConfigured = Boolean(h.aiConfigured);
  } catch (err) {
    announce(err.message, true);
  }
  if (user) {
    try {
      const p = await api('GET', '/profile' + qs({ userId: user.userId }));
      setUser(p.user);
    } catch (err) {
      if (!err.network) setUser(null);
    }
  }
  addEventListener('hashchange', () => rerender());
  await rerender();
  requestAnimationFrame(() => document.documentElement.classList.remove('workspace-entry'));
}
start();
