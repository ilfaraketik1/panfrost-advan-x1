export type ThemeMode = "dark" | "light";

export type MaterialPaletteId =
  | "monochrome"
  | "ocean"
  | "emerald"
  | "violet"
  | "amber"
  | "crimson";

export interface MaterialPaletteInfo {
  id: MaterialPaletteId;
  label: string;
  swatchLight: string;
  swatchDark: string;
  containerLight: string;
  containerDark: string;
}

export const MATERIAL_PALETTES: MaterialPaletteInfo[] = [
  {
    id: "monochrome",
    label: "Monochrome",
    swatchLight: "#1F2124",
    swatchDark: "#E2E2E6",
    containerLight: "#E2E4E9",
    containerDark: "#33363C",
  },
  {
    id: "ocean",
    label: "Ocean Blue",
    swatchLight: "#1B6EF3",
    swatchDark: "#A8C7FA",
    containerLight: "#D3E3FD",
    containerDark: "#0842A0",
  },
  {
    id: "emerald",
    label: "Emerald",
    swatchLight: "#006C4C",
    swatchDark: "#6CDCA7",
    containerLight: "#89F8C7",
    containerDark: "#005138",
  },
  {
    id: "violet",
    label: "Violet",
    swatchLight: "#5B4FCF",
    swatchDark: "#C7BFFF",
    containerLight: "#E4DFFF",
    containerDark: "#4336B5",
  },
  {
    id: "amber",
    label: "Amber",
    swatchLight: "#8B5000",
    swatchDark: "#FFB86B",
    containerLight: "#FFDCBC",
    containerDark: "#6A3B00",
  },
  {
    id: "crimson",
    label: "Crimson",
    swatchLight: "#B3261E",
    swatchDark: "#F2B8B5",
    containerLight: "#F9DEDC",
    containerDark: "#8C1D18",
  },
];

const STORAGE_MODE_KEY = "ax1_theme_mode";
const STORAGE_PALETTE_KEY = "ax1_theme_palette";

export function loadThemeMode(): ThemeMode {
  if (typeof window === "undefined") return "dark";
  const saved = window.localStorage.getItem(STORAGE_MODE_KEY);
  return saved === "light" || saved === "dark" ? saved : "dark";
}

export function saveThemeMode(mode: ThemeMode): void {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_MODE_KEY, mode);
  } catch {
    // ignore storage quota errors
  }
}

export function loadMaterialPalette(): MaterialPaletteId {
  if (typeof window === "undefined") return "ocean";
  const saved = window.localStorage.getItem(STORAGE_PALETTE_KEY);
  return MATERIAL_PALETTES.some((p) => p.id === saved)
    ? (saved as MaterialPaletteId)
    : "ocean";
}

export function saveMaterialPalette(palette: MaterialPaletteId): void {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_PALETTE_KEY, palette);
  } catch {
    // ignore storage quota errors
  }
}
