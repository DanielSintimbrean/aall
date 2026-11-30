import { useQuery } from "@tanstack/react-query";
import React, { useState } from "react";
import { Alert, Switch, Text, View } from "react-native";
import { colors } from "../../theme";
import { Button, Card, FieldError, Notice, Page, Section, TimeField } from "../../ui";
import { native } from "./native";

type Settings = { on: boolean; start: string; end: string };
type Loaded = { settings: Settings; song: string | null; notifications: boolean; alarms: boolean };

const load = (): Loaded => JSON.parse(native.load());

export function MorningMusic() {
  const status = useQuery({ queryKey: ["morning-music"], queryFn: load });
  const [settings, setSettings] = useState(() => load().settings);
  const valid = settings.start < settings.end;
  const change = (next: Settings) => {
    setSettings(next);
    if (next.start < next.end) {
      native.save(JSON.stringify(next));
      void status.refetch();
    }
  };
  const pick = async () => {
    try {
      if (await native.pick()) void status.refetch();
    } catch {
      Alert.alert("No se ha podido guardar la canción", "Prueba con otro archivo.");
    }
  };
  const song = status.data?.song;
  const missing = status.data && [
    !status.data.alarms && {
      kind: "alarms" as const,
      text: "Sin alarmas exactas, la mañana puede empezar o terminar tarde.",
      action: "Permitir alarmas exactas",
    },
    !status.data.notifications && {
      kind: "notifications" as const,
      text: "Las notificaciones de aall están desactivadas.",
      action: "Activar notificaciones",
    },
  ];
  return (
    <Page>
      <Card className="flex-row items-center gap-3 p-4">
        <View className="flex-1 gap-1">
          <Text className="text-base font-semibold text-ink">Sonar por la mañana</Text>
          <Text className="text-sm text-muted">
            Suena una vez al día, en el primer desbloqueo con audio Bluetooth conectado.
          </Text>
        </View>
        <Switch
          accessibilityLabel="Sonar por la mañana"
          value={settings.on}
          disabled={!valid}
          onValueChange={(on) => change({ ...settings, on })}
          trackColor={{ true: colors.accent }}
        />
      </Card>
      {settings.on &&
        missing?.map(
          (m) =>
            m && (
              <View key={m.kind} className="gap-2">
                <Notice tone="warn">{m.text}</Notice>
                <Button
                  title={m.action}
                  variant="secondary"
                  onPress={() => native.openSettings(m.kind)}
                />
              </View>
            ),
        )}
      <Section title="Canción">
        <Card className="gap-4 p-4">
          <Text className="text-base text-ink">{song ?? "Ninguna"}</Text>
          <Button
            title={song ? "Cambiar canción" : "Elegir canción"}
            variant="secondary"
            icon="music-note"
            compact
            onPress={pick}
          />
        </Card>
      </Section>
      {settings.on && !song && <Notice tone="warn">Elige una canción para que suene.</Notice>}
      <Section title="Mañana">
        <Card className="gap-4 p-4">
          <View className="flex-row gap-2">
            <TimeField
              label="Desde"
              value={settings.start}
              onChange={(start) => change({ ...settings, start })}
            />
            <TimeField
              label="Hasta"
              value={settings.end}
              onChange={(end) => change({ ...settings, end })}
            />
          </View>
          {!valid && <FieldError>La mañana debe empezar antes de terminar.</FieldError>}
        </Card>
      </Section>
    </Page>
  );
}
