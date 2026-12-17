const LANGUAGES = {
  javascript: { label: "JavaScript", short: "JS", bg: "#f7df1e", fg: "#111827" },
  typescript: { label: "TypeScript", short: "TS", bg: "#3178c6", fg: "#ffffff" },
  python: { label: "Python", short: "Py", bg: "#3776ab", fg: "#ffffff" },
  java: { label: "Java", short: "Jv", bg: "#e76f00", fg: "#ffffff" },
  "jupyter notebook": { label: "Jupyter Notebook", short: "Jp", bg: "#f37626", fg: "#ffffff" },
  html: { label: "HTML", short: "H", bg: "#e34f26", fg: "#ffffff" },
  css: { label: "CSS", short: "C", bg: "#1572b6", fg: "#ffffff" },
  scss: { label: "SCSS", short: "Sc", bg: "#cc6699", fg: "#ffffff" },
  c: { label: "C", short: "C", bg: "#555555", fg: "#ffffff" },
  "c++": { label: "C++", short: "C+", bg: "#00599c", fg: "#ffffff" },
  "c#": { label: "C#", short: "C#", bg: "#68217a", fg: "#ffffff" },
  go: { label: "Go", short: "Go", bg: "#00add8", fg: "#ffffff" },
  rust: { label: "Rust", short: "Rs", bg: "#b7410e", fg: "#ffffff" },
  php: { label: "PHP", short: "Ph", bg: "#777bb4", fg: "#ffffff" },
  ruby: { label: "Ruby", short: "Rb", bg: "#cc342d", fg: "#ffffff" },
  kotlin: { label: "Kotlin", short: "Kt", bg: "#7f52ff", fg: "#ffffff" },
  swift: { label: "Swift", short: "Sw", bg: "#f05138", fg: "#ffffff" },
  dart: { label: "Dart", short: "Da", bg: "#0175c2", fg: "#ffffff" },
  shell: { label: "Shell", short: "$", bg: "#4eaa25", fg: "#ffffff" },
  vue: { label: "Vue", short: "Vu", bg: "#42b883", fg: "#ffffff" },
  dockerfile: { label: "Dockerfile", short: "Dk", bg: "#2496ed", fg: "#ffffff" },
};

export function getLanguageMeta(language) {
  if (!language) {
    return { label: "No language", short: "–", bg: "#6b7280", fg: "#ffffff" };
  }

  const known = LANGUAGES[language.toLowerCase()];
  if (known) return known;

  return {
    label: language,
    short: language.slice(0, 2),
    bg: "#6b7280",
    fg: "#ffffff",
  };
}

export function getLanguageLabel(language) {
  return getLanguageMeta(language).label;
}