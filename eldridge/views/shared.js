/* Shared chrome for the 48 Eldridge studies. No network. */
(function () {
  const APPS = [
    { id: "netflix", name: "Netflix", mark: "N" },
    { id: "youtube", name: "YouTube", mark: "Y" },
    { id: "prime", name: "Prime Video", mark: "P" },
    { id: "disney", name: "Disney+", mark: "D+" },
    { id: "apple", name: "Apple TV", mark: "tv" },
  ];

  const WEEK = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
  const MONTH = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

  function params() {
    return new URLSearchParams(window.location.search);
  }

  function when() {
    const given = params().get("at");
    if (!given) return new Date();
    const parsed = new Date(given);
    return Number.isNaN(parsed.getTime()) ? new Date() : parsed;
  }

  function frozen() {
    return params().get("still") === "1";
  }

  function pad(value) {
    return String(value).padStart(2, "0");
  }

  function longDate(date) {
    return WEEK[date.getDay()] + " " + date.getDate() + " " + MONTH[date.getMonth()];
  }

  function clock12(date) {
    const hour = date.getHours() % 12 || 12;
    return {
      h: String(hour),
      m: pad(date.getMinutes()),
      ap: date.getHours() >= 12 ? "PM" : "AM",
    };
  }

  function mount() {
    const focus = document.body.dataset.focus || "netflix";
    const dock = document.getElementById("dock");
    if (dock) {
      dock.innerHTML = APPS.map((app) => (
        '<div class="app' + (app.id === focus ? " is-focus" : "") + '" role="listitem">'
        + '<div class="mark" aria-hidden="true">' + app.mark + "</div>"
        + '<div class="name">' + app.name + "</div></div>"
      )).join("");
    }
    const chrome = document.getElementById("chrome");
    if (chrome && !chrome.dataset.ready) {
      chrome.innerHTML = '<p class="brand">48 Eldridge</p>'
        + '<div class="pills"><span>Inputs</span><span>Wi-Fi</span><span>Settings</span></div>';
      chrome.dataset.ready = "1";
    }
    document.fonts.ready.then(() => {
      document.documentElement.dataset.fonts = "ready";
    });
  }

  function onSecond(draw) {
    draw(when());
    if (frozen()) return;
    window.setInterval(() => draw(when()), 1000);
  }

  function analog(date) {
    const hour = date.getHours() % 12;
    const minute = date.getMinutes();
    const second = date.getSeconds();
    const hourAngle = (hour + minute / 60) * 30;
    const minuteAngle = (minute + second / 60) * 6;
    const secondAngle = second * 6;
    const ticks = [];
    for (let index = 0; index < 60; index += 1) {
      const major = index % 5 === 0;
      const angle = (index / 60) * Math.PI * 2;
      const inner = major ? 40.5 : 44.6;
      const outer = 47.4;
      const x1 = 50 + inner * Math.sin(angle);
      const y1 = 50 - inner * Math.cos(angle);
      const x2 = 50 + outer * Math.sin(angle);
      const y2 = 50 - outer * Math.cos(angle);
      ticks.push(
        '<line x1="' + x1.toFixed(2) + '" y1="' + y1.toFixed(2)
        + '" x2="' + x2.toFixed(2) + '" y2="' + y2.toFixed(2)
        + '" stroke="' + (major ? "#1A1916" : "rgba(26,25,22,0.38)")
        + '" stroke-width="' + (major ? "0.7" : "0.35") + '" stroke-linecap="round"/>'
      );
    }
    return '<svg class="analog" viewBox="0 0 100 100" aria-hidden="true">'
      + '<circle cx="50" cy="50" r="48.4" fill="none" stroke="#1A1916" stroke-width="0.35"/>'
      + ticks.join("")
      + '<line x1="50" y1="50" x2="50" y2="28" stroke="#1A1916" stroke-width="1.2" stroke-linecap="round" transform="rotate(' + hourAngle.toFixed(2) + ' 50 50)"/>'
      + '<line x1="50" y1="50" x2="50" y2="16" stroke="#1A1916" stroke-width="0.55" stroke-linecap="round" transform="rotate(' + minuteAngle.toFixed(2) + ' 50 50)"/>'
      + '<line x1="50" y1="56" x2="50" y2="12" stroke="#3C6E73" stroke-width="0.32" stroke-linecap="round" transform="rotate(' + secondAngle.toFixed(2) + ' 50 50)"/>'
      + '<circle cx="50" cy="50" r="1.15" fill="#1A1916"/>'
      + '<circle cx="50" cy="50" r="0.42" fill="#F3F0E8"/>'
      + "</svg>";
  }

  function money(value) {
    return Math.round(value).toLocaleString("en-US");
  }

  function percent(change) {
    const sign = change > 0 ? "+" : change < 0 ? "\u2212" : "";
    return sign + Math.abs(change * 100).toFixed(1) + "%";
  }

  function sparkline(series, color) {
    const min = Math.min.apply(null, series);
    const max = Math.max.apply(null, series);
    const span = max - min || 1;
    const width = 220;
    const height = 56;
    const pad = 4;
    const points = series.map((value, index) => {
      const x = pad + (index * (width - pad * 2)) / (series.length - 1);
      const y = pad + (1 - (value - min) / span) * (height - pad * 2);
      return x.toFixed(1) + "," + y.toFixed(1);
    }).join(" ");
    return '<svg viewBox="0 0 ' + width + " " + height + '" width="220" height="56" aria-hidden="true">'
      + '<polyline fill="none" stroke="' + color + '" stroke-width="1.6" stroke-linejoin="round" stroke-linecap="round" points="' + points + '"/>'
      + "</svg>";
  }

  function quotes() {
    const book = window.ELDRIDGE_MARKETS;
    if (!book || !book.quotes) return [];
    return book.quotes;
  }

  function weather() {
    return window.ELDRIDGE_WEATHER || null;
  }

  function puzzleFor(date) {
    const set = window.ELDRIDGE_PUZZLES || [];
    if (!set.length) return null;
    const start = Date.UTC(date.getFullYear(), 0, 0);
    const today = Date.UTC(date.getFullYear(), date.getMonth(), date.getDate());
    const day = Math.round((today - start) / 86400000);
    const index = ((day % set.length) + set.length) % set.length;
    return Object.assign({ index: index, count: set.length }, set[index]);
  }

  function tideLine() {
    const book = quotes();
    const sky = weather();
    const bitcoin = book.find((quote) => quote.symbol === "BTC");
    let move = "quiet";
    if (bitcoin && bitcoin.change > 0.005) move = "a little higher";
    if (bitcoin && bitcoin.change < -0.005) move = "a little lower";
    const light = sky && sky.sky ? sky.sky : "the light is even";
    return "Bitcoin is " + move + ", " + light + ", and nothing needs you yet.";
  }

  function manifest() {
    return window.ELDRIDGE_MANIFEST || { ready: [] };
  }

  window.Eldridge = {
    mount: mount,
    when: when,
    frozen: frozen,
    onSecond: onSecond,
    analog: analog,
    longDate: longDate,
    clock12: clock12,
    pad: pad,
    money: money,
    percent: percent,
    sparkline: sparkline,
    quotes: quotes,
    weather: weather,
    puzzleFor: puzzleFor,
    tideLine: tideLine,
    manifest: manifest,
  };
}());
