import { requireOptionalNativeModule } from "expo-modules-core";

type Native = {
  load(): string;
  save(checklists: string): void;
  openSettings(kind: "overlay" | "alarms" | "notifications"): void;
};

// Optional so importing this file does not break the install message in Expo Go.
export const native = requireOptionalNativeModule<Native>("Checklists")!;
