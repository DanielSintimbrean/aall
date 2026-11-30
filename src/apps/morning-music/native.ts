import { requireOptionalNativeModule } from "expo-modules-core";

type Native = {
  load(): string;
  save(settings: string): void;
  /** True once the picked song is copied into aall, false when the picker was cancelled. */
  pick(): Promise<boolean>;
  openSettings(kind: "alarms" | "notifications"): void;
};

// Optional so importing this file does not break the install message in Expo Go.
export const native = requireOptionalNativeModule<Native>("MorningMusic")!;
