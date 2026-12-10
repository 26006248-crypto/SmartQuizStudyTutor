export const studyTimeZone = 'Asia/Kuala_Lumpur';
const dayFormatter = new Intl.DateTimeFormat('en-CA', {
  timeZone: studyTimeZone, year: 'numeric', month: '2-digit', day: '2-digit',
});

export function dayKey(instant = new Date()) {
  const date = new Date(instant);
  if (!Number.isFinite(date.getTime())) return '';
  const fields = Object.fromEntries(dayFormatter.formatToParts(date).map(part => [part.type, part.value]));
  return `${fields.year}-${fields.month}-${fields.day}`;
}

const calendarDate = day => new Date(`${day}T12:00:00Z`);
const calendarKey = date => date.toISOString().slice(0, 10);

export function formatDay(day, options) {
  return new Intl.DateTimeFormat('en', { ...options, timeZone: 'UTC' }).format(calendarDate(day));
}

export function moveDay(day, count) {
  const date = calendarDate(day);
  date.setUTCDate(date.getUTCDate() + count);
  return calendarKey(date);
}

export function startOfMonth(day) { return `${day.slice(0, 7)}-01`; }

export function moveMonth(day, count) {
  const date = calendarDate(startOfMonth(day));
  date.setUTCMonth(date.getUTCMonth() + count);
  return calendarKey(date);
}

export function startOfWeek(day) {
  return moveDay(day, -((calendarDate(day).getUTCDay() + 6) % 7));
}

export function monthDays(month) {
  const end = moveMonth(month, 1);
  const first = startOfWeek(month);
  const last = moveDay(startOfWeek(moveDay(end, -1)), 6);
  const days = [];
  for (let day = first; day <= last; day = moveDay(day, 1)) days.push(day);
  return days;
}

export function recordedAttempts(attempts) {
  return attempts.flatMap(attempt => {
    const day = attempt.date ? dayKey(attempt.date) : '';
    return day ? [{ ...attempt, day }] : [];
  });
}

export function between(attempts, start, end) {
  return attempts.filter(attempt => attempt.day >= start && attempt.day < end);
}

export function summarizeAttempts(attempts) {
  const totals = attempts.reduce((sum, attempt) => ({
    questions: sum.questions + (Number(attempt.total) || 0),
    correct: sum.correct + (Number(attempt.correct) || 0),
    minutes: sum.minutes + (Number(attempt.minutes) || 0),
  }), { questions: 0, correct: 0, minutes: 0 });
  return { ...totals, quizzes: attempts.length, accuracy: totals.questions ? Math.round(100 * totals.correct / totals.questions) : null };
}

export function topicStats(attempts, topicNames) {
  const counts = new Map(topicNames.map(topic => [topic, { total: 0, correct: 0 }]));
  for (const attempt of attempts) {
    for (const entry of attempt.answers || []) {
      const topic = counts.get(entry.question?.topic);
      if (topic) {
        topic.total += 1;
        topic.correct += Number(entry.correct === true);
      }
    }
  }
  return counts;
}

export function practiceStreak(attempts, day) {
  const days = new Set(attempts.map(attempt => attempt.day));
  let date = days.has(day) ? day : moveDay(day, -1);
  let count = 0;
  while (days.has(date)) {
    count += 1;
    date = moveDay(date, -1);
  }
  return count;
}

export function trendBuckets(attempts, period, today) {
  const weekly = period === 'weekly';
  const monthly = period === 'monthly';
  const count = weekly || monthly ? 6 : 7;
  return Array.from({ length: count }, (_, index) => {
    const offset = index - count + 1;
    const start = weekly ? moveDay(startOfWeek(today), offset * 7) : monthly ? moveMonth(today, offset) : moveDay(today, offset);
    const end = monthly ? moveMonth(start, 1) : moveDay(start, weekly ? 7 : 1);
    const label = formatDay(start, monthly ? { month: 'short' } : { month: 'short', day: 'numeric' });
    return { start, end, label, ...summarizeAttempts(between(attempts, start, end)) };
  });
}

export function trendSegments(buckets) {
  const points = buckets.flatMap((bucket, index) => bucket.accuracy === null ? [] : [{
    ...bucket, index, x: 5 + index * 90 / (buckets.length - 1), y: 95 - bucket.accuracy * .9,
  }]);
  const path = points.map((point, index) => {
    const previous = points[index - 1];
    if (!previous) return `M ${point.x} ${point.y}`;
    const middle = (previous.x + point.x) / 2;
    return `C ${middle} ${previous.y}, ${middle} ${point.y}, ${point.x} ${point.y}`;
  }).join(' ');
  return { points, path };
}
