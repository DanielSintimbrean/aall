import limits from "../../limits.json";

export type Checklist = {
  id: string;
  title: string;
  start: string;
  end: string;
  days: number[];
  items: string[];
};
export type Loaded = {
  checklists: Checklist[];
  overlay: boolean;
  notifications: boolean;
  alarms: boolean;
};

export const { maxLists, maxItems, maxText } = limits.checklists;

export function blank(): Checklist {
  const id = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
  return { id, title: "", start: "06:00", end: "12:00", days: [1, 2, 3, 4, 5], items: [""] };
}

/** What native stores: trimmed text without empty items. */
export function cleaned(checklists: Checklist[]): Checklist[] {
  return checklists.map((c) => ({
    ...c,
    title: c.title.trim(),
    items: c.items.map((item) => item.trim()).filter(Boolean),
  }));
}

export function problem(checklist: Checklist): string | null {
  const [c] = cleaned([checklist]);
  if (!c.title) return "Escribe un nombre.";
  if (!c.days.length) return "Selecciona al menos un día.";
  if (!c.items.length) return "Añade al menos una tarea.";
  if (new Set(c.items).size !== c.items.length) return "Hay tareas repetidas.";
  return null;
}
