const paths = {
  notebook: '<rect x="5" y="3.5" width="14" height="17" rx="3"/><path d="M9 3.5v17M12 8.5h4M12 12h4"/>',
  medal: '<circle cx="12" cy="9.5" r="5.8"/><path d="m8.2 14-1 6 4.8-2.1 4.8 2.1-1-6m-5.5-4.4 1.1 1.1 2.3-2.4"/>',
  mail: '<rect x="3.5" y="5.5" width="17" height="13" rx="3"/><path d="m4.5 7 7.5 5.3L19.5 7"/>',
  lock: '<rect x="5.5" y="10" width="13" height="10" rx="2.8"/><path d="M8.5 10V7.5a3.5 3.5 0 0 1 7 0V10M12 14.5v1.8"/>',
  sprout: '<path d="M12 21v-8m0 2C7 15 4 12 4 7c5 0 8 2 8 8Zm0-1c0-6 3-9 8-9 0 5-3 9-8 9ZM7 21h10"/>',
  'arrow-right': '<path d="M5 12h14m-6-6 6 6-6 6"/>',
  'arrow-left': '<path d="M19 12H5m6 6-6-6 6-6"/>',
  'arrow-up-right': '<path d="M7 17 17 7M7 7h10v10"/>',
  'arrow-down': '<path d="M12 4v15m-6-6 6 6 6-6"/>',
  'chevron-right': '<path d="m9 18 6-6-6-6"/>',
  sparkles: '<path d="M10 3 8.1 8.1 3 10l5.1 1.9L10 17l1.9-5.1L17 10l-5.1-1.9L10 3Zm8 10 1.1 2.9L22 17l-2.9 1.1L18 21l-1.1-2.9L14 17l2.9-1.1L18 13Z"/>',
  play: '<path d="m9 6 10 6-10 6V6Z"/>',
  files: '<path d="M15 2H7a2 2 0 0 0-2 2v12m14 6H10a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2h5l6 6v9a2 2 0 0 1-2 2Zm-4-17v5a1 1 0 0 0 1 1h5m-9 4h5m-5 3h5"/>',
  layers: '<path d="m12 3 9 5-9 5-9-5 9-5Zm-9 9 9 5 9-5M3 16l9 5 9-5"/>',
  radar: '<path d="M21 12a9 9 0 1 1-9-9m5 9a5 5 0 1 1-5-5m0 5 7-7m-1-2v3h3"/><circle cx="12" cy="12" r="1"/>',
  flame: '<path d="M12 22c4 0 7-2.9 7-6.5 0-2.5-1.1-4-2.5-5.5-.2 2-1.2 2.8-2 3.2.7-4.4-1.8-7.4-4.2-9.2.6 3.6-.5 5.8-2.2 7.5C6.5 13.1 5 14.6 5 17c0 2.8 3 5 7 5Z"/><path d="M10 20c0-1.4.9-2.2 2-3.4 1.1 1.2 2 2 2 3.4"/>',
  dashboard: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
  chart: '<path d="M3 3v17h18M8 16v-4m5 4V8m5 8V5"/>',
  book: '<path d="M12 21c-2.5-2.2-5.3-3.1-9-3V4c3.7-.1 6.5.8 9 3 2.5-2.2 5.3-3.1 9-3v14c-3.7-.1-6.5.8-9 3Zm0-14v14"/>',
  message: '<path d="M21 11.5a8.5 8.5 0 0 1-8.5 8.5c-1.2 0-2.4-.2-3.4-.7L3 21l1.6-4.7a8.5 8.5 0 1 1 16.4-4.8Z"/><path d="M8 11h8m-8 4h5"/>',
  trophy: '<path d="M8 21h8m-4-4v4M7 4h10v7a5 5 0 0 1-10 0V4Zm0 2H3v2a4 4 0 0 0 4 4m10-6h4v2a4 4 0 0 1-4 4"/>',
  check: '<path d="m5 12 4 4L19 6"/>',
  x: '<path d="m6 6 12 12m0-12L6 18"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  menu: '<path d="M4 6h16M4 12h16M4 18h16"/>',
  sliders: '<path d="M4 7h7m4 0h5M4 17h4m4 0h8"/><circle cx="13" cy="7" r="2"/><circle cx="10" cy="17" r="2"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>',
  target: '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="5"/><circle cx="12" cy="12" r="1"/>',
  upload: '<path d="M4 16v4h16v-4m-8 1V4m-5 5 5-5 5 5"/>',
  edit: '<path d="m14 6 4 4M4 20l4.5-.8L20 7.7 16.3 4 4.8 15.5 4 20Z"/>',
  people: '<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2m20 0v-2a4 4 0 0 0-3-3.9M16 3.2a4 4 0 0 1 0 7.6"/><circle cx="9" cy="7" r="4"/>',
  info: '<circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/>',
  settings: '<circle cx="12" cy="12" r="3"/><path d="M10 3h4l.6 2.5 2.1 1.2 2.5-.7 2 3.5-1.9 1.8v2.4l1.9 1.8-2 3.5-2.5-.7-2.1 1.2L14 22h-4l-.6-2.5-2.1-1.2-2.5.7-2-3.5 1.9-1.8v-2.4L2.8 9.5l2-3.5 2.5.7 2.1-1.2L10 3Z"/>',
  // Added for SmartQuiz backend features (same stroke style).
  trash: '<path d="M4 7h16M10 7V4.5h4V7M6.5 7l1 13h9l1-13M10 11v5m4-5v5"/>',
  download: '<path d="M4 16v4h16v-4m-8-12v12m-5-5 5 5 5-5"/>',
  logout: '<path d="M10 4H5.5A1.5 1.5 0 0 0 4 5.5v13A1.5 1.5 0 0 0 5.5 20H10m4-12 4 4-4 4m4-4H9"/>',
  volume: '<path d="M4 9.5h3.5L12 5.5v13l-4.5-4H4Z"/><path d="M15.5 9.2a4 4 0 0 1 0 5.6M18 6.7a7.5 7.5 0 0 1 0 10.6"/>',
  'volume-off': '<path d="M4 9.5h3.5L12 5.5v13l-4.5-4H4Z"/><path d="m16 9.5 5 5m0-5-5 5"/>',
  bank: '<path d="M3 9.5 12 4l9 5.5M5 10.5v7m4.7-7v7m4.6-7v7M19 10.5v7M3 20h18"/>',
};

export function icon(name, size = 20) {
  return '<svg width="' + size + '" height="' + size + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + (paths[name] || '') + '</svg>';
}

export function paintIcons(container = document) {
  for (const element of container.querySelectorAll('[data-icon]')) {
    element.innerHTML = icon(element.dataset.icon);
  }
}
