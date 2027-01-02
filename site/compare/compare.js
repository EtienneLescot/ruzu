/* Shared theme + bilingual FR/EN helper for ruzu.me/compare/*
 * Static HTML is rendered in clean English by default for global crawlers.
 * Elements with data-fr / data-fr-html seamlessly swap to French when FR is active.
 */
(function () {
  const root = document.documentElement;

  // 1. Theme persistence (shared across ruzu.me and /compare/*)
  const savedTheme = localStorage.getItem("ruzu_theme");
  if (savedTheme === "dark" || savedTheme === "light") {
    root.setAttribute("data-theme", savedTheme);
  }

  const themeBtn = document.getElementById("theme-toggle");
  if (themeBtn) {
    themeBtn.addEventListener("click", function () {
      const isDark =
        root.getAttribute("data-theme") === "dark" ||
        (!root.getAttribute("data-theme") &&
          window.matchMedia("(prefers-color-scheme: dark)").matches);
      const next = isDark ? "light" : "dark";
      root.setAttribute("data-theme", next);
      localStorage.setItem("ruzu_theme", next);
    });
  }

  // 2. Bilingual FR/EN toggle (?lang=fr|en -> localStorage -> navigator.language)
  function detectLang() {
    const q = new URLSearchParams(window.location.search).get("lang");
    if (q === "fr" || q === "en") {
      localStorage.setItem("ruzu_lang", q);
      return q;
    }
    const saved = localStorage.getItem("ruzu_lang");
    if (saved === "fr" || saved === "en") return saved;
    return (navigator.language || "en").toLowerCase().startsWith("fr") ? "fr" : "en";
  }

  const titleEl = document.querySelector("title");
  const descEl = document.querySelector('meta[name="description"]');
  const langBtn = document.getElementById("lang-toggle");

  // Snapshot original static English text once so toggling back to EN is lossless
  const enTitle = titleEl ? titleEl.textContent : "";
  const enDesc = descEl ? descEl.getAttribute("content") || "" : "";

  document.querySelectorAll("[data-fr]").forEach(function (el) {
    if (!el.hasAttribute("data-en")) {
      el.setAttribute("data-en", el.textContent);
    }
  });
  document.querySelectorAll("[data-fr-html]").forEach(function (el) {
    if (!el.hasAttribute("data-en-html")) {
      el.setAttribute("data-en-html", el.innerHTML);
    }
  });
  document.querySelectorAll("[data-fr-href]").forEach(function (el) {
    if (!el.hasAttribute("data-en-href")) {
      el.setAttribute("data-en-href", el.getAttribute("href") || "");
    }
  });

  function syncTableHints() {
    document.querySelectorAll(".table-hint").forEach(function (hint) {
      const shell = hint.nextElementSibling;
      if (!shell || !shell.classList.contains("table-shell")) return;
      hint.style.display = shell.scrollWidth > shell.clientWidth + 2 ? "block" : "none";
    });
  }

  function applyLang(lang) {
    root.lang = lang;
    if (titleEl) {
      const frT = titleEl.getAttribute("data-fr");
      titleEl.textContent = lang === "fr" && frT ? frT : enTitle;
    }
    if (descEl) {
      const frD = descEl.getAttribute("data-fr");
      if (lang === "fr" && frD) descEl.setAttribute("content", frD);
      else descEl.setAttribute("content", enDesc);
    }
    document.querySelectorAll("[data-fr]").forEach(function (el) {
      el.textContent = lang === "fr" ? el.getAttribute("data-fr") : el.getAttribute("data-en");
    });
    document.querySelectorAll("[data-fr-html]").forEach(function (el) {
      el.innerHTML = lang === "fr" ? el.getAttribute("data-fr-html") : el.getAttribute("data-en-html");
    });
    document.querySelectorAll("[data-fr-href]").forEach(function (el) {
      el.setAttribute("href", lang === "fr" ? el.getAttribute("data-fr-href") : el.getAttribute("data-en-href"));
    });
    if (langBtn) {
      langBtn.textContent = lang === "fr" ? "EN" : "FR";
      langBtn.setAttribute("aria-label", lang === "fr" ? "Switch to English" : "Passer en français");
    }
    window.requestAnimationFrame(syncTableHints);
  }

  let currentLang = detectLang();
  applyLang(currentLang);
  window.addEventListener("resize", syncTableHints);
  window.addEventListener("load", syncTableHints);

  if (langBtn) {
    langBtn.addEventListener("click", function () {
      currentLang = currentLang === "fr" ? "en" : "fr";
      localStorage.setItem("ruzu_lang", currentLang);
      applyLang(currentLang);
    });
  }
})();
