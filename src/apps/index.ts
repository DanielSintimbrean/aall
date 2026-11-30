import type { ComponentType } from "react";
import type { IconName } from "../ui";
import { Checklists } from "./checklists/Checklists";
import { MorningMusic } from "./morning-music/MorningMusic";
import { Movent } from "./movent/Movent";
import { tick } from "./movent/tick";

export const apps: {
  route: "Movent" | "Checklists" | "MorningMusic";
  title: string;
  subtitle: string;
  icon: IconName;
  screen: ComponentType;
  /** A headless JS task the app's native service starts by name. */
  task?: { name: string; run: () => Promise<void> };
}[] = [
  {
    route: "Movent",
    title: "Movent",
    subtitle: "Buses en Cascada de les Moles",
    icon: "bus-clock",
    screen: Movent,
    task: { name: "MoventTick", run: tick },
  },
  {
    route: "Checklists",
    title: "Checklists",
    subtitle: "Al desbloquear por la mañana y por la noche",
    icon: "checkbox-marked-outline",
    screen: Checklists,
  },
  {
    route: "MorningMusic",
    title: "Música de mañana",
    subtitle: "Al desbloquear con audio Bluetooth",
    icon: "music-note",
    screen: MorningMusic,
  },
];
