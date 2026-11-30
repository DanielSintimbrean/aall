import { usePreventRemove, useNavigation } from "@react-navigation/native";
import { useQuery } from "@tanstack/react-query";
import React, { useState } from "react";
import { Alert, Pressable, Text, TextInput, ToastAndroid, View } from "react-native";
import { isOvernight } from "../../model";
import { colors } from "../../theme";
import {
  BottomBar,
  Button,
  Card,
  DayPicker,
  FieldError,
  Icon,
  Input,
  KeyboardScreen,
  Notice,
  Page,
  Section,
  TimeField,
} from "../../ui";
import {
  blank,
  cleaned,
  maxItems,
  maxLists,
  maxText,
  problem,
  type Checklist,
  type Loaded,
} from "./checklists";
import { native } from "./native";

const load = (): Loaded => JSON.parse(native.load());

export function Checklists() {
  const navigation = useNavigation();
  const status = useQuery({ queryKey: ["checklists"], queryFn: load });
  const [saved, setSaved] = useState(() => load().checklists);
  const [draft, setDraft] = useState(saved);
  const dirty = JSON.stringify(cleaned(draft)) !== JSON.stringify(saved);
  const valid = draft.every((c) => !problem(c));
  usePreventRemove(dirty, ({ data }) => {
    Alert.alert("¿Descartar los cambios?", "Las checklists no se han guardado.", [
      { text: "Seguir editando", style: "cancel" },
      { text: "Descartar", style: "destructive", onPress: () => navigation.dispatch(data.action) },
    ]);
  });
  const edit = (id: string, change: (c: Checklist) => Checklist) =>
    setDraft((list) => list.map((c) => (c.id === id ? change(c) : c)));
  const save = () => {
    try {
      const next = cleaned(draft);
      native.save(JSON.stringify(next));
      setSaved(next);
      setDraft(next);
      void status.refetch();
      ToastAndroid.show("Guardado", ToastAndroid.SHORT);
    } catch {
      Alert.alert("No se ha podido guardar", "Revisa las checklists e inténtalo de nuevo.");
    }
  };
  const missing = status.data && [
    !status.data.overlay && {
      kind: "overlay" as const,
      text: "Sin el permiso para mostrarse sobre otras aplicaciones, la checklist no puede aparecer.",
      action: "Permitir mostrar sobre otras aplicaciones",
    },
    !status.data.alarms && {
      kind: "alarms" as const,
      text: "Sin alarmas exactas, la checklist puede empezar o terminar tarde.",
      action: "Permitir alarmas exactas",
    },
    !status.data.notifications && {
      kind: "notifications" as const,
      text: "Las notificaciones de aall están desactivadas.",
      action: "Activar notificaciones",
    },
  ];
  return (
    <KeyboardScreen>
      <Page bare>
        <Text className="px-1 text-base leading-6 text-muted">
          Cada checklist aparece en el primer desbloqueo dentro de su horario y ocupa la pantalla
          hasta que marques todas las tareas o termine el horario.
        </Text>
        {missing?.map(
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
        {draft.map((checklist, index) => (
          <ChecklistCard
            key={checklist.id}
            checklist={checklist}
            label={`Checklist ${index + 1}`}
            onChange={(change) => edit(checklist.id, change)}
            onRemove={() => setDraft((list) => list.filter((c) => c.id !== checklist.id))}
          />
        ))}
        {draft.length < maxLists && (
          <Button
            title="Añadir checklist"
            variant="outline"
            icon="plus"
            onPress={() => setDraft((list) => [...list, blank()])}
          />
        )}
      </Page>
      <BottomBar>
        <Button title="Guardar" disabled={!dirty || !valid} onPress={save} />
      </BottomBar>
    </KeyboardScreen>
  );
}

function ChecklistCard({
  checklist,
  label,
  onChange,
  onRemove,
}: {
  checklist: Checklist;
  label: string;
  onChange(change: (c: Checklist) => Checklist): void;
  onRemove(): void;
}) {
  const error = problem(checklist);
  const setItem = (index: number, value: string) =>
    onChange((c) => ({ ...c, items: c.items.map((item, i) => (i === index ? value : item)) }));
  return (
    <Section title={label}>
      <Card className="gap-4 p-4">
        <Input
          label="Nombre"
          value={checklist.title}
          maxLength={maxText}
          autoCapitalize="sentences"
          placeholder="Mañana de clase"
          onChangeText={(title) => onChange((c) => ({ ...c, title }))}
        />
        <View className="flex-row gap-2">
          <TimeField
            label="Desde"
            value={checklist.start}
            onChange={(start) => onChange((c) => ({ ...c, start }))}
          />
          <TimeField
            label={isOvernight(checklist) ? "Hasta · día siguiente" : "Hasta"}
            value={checklist.end}
            onChange={(end) => onChange((c) => ({ ...c, end }))}
          />
        </View>
        <DayPicker
          days={checklist.days}
          onToggle={(day) =>
            onChange((c) => ({
              ...c,
              days: c.days.includes(day) ? c.days.filter((d) => d !== day) : [...c.days, day],
            }))
          }
        />
        <View className="gap-2">
          <Text className="px-1 text-sm font-semibold text-muted">Tareas</Text>
          {checklist.items.map((item, index) => (
            <View key={index} className="flex-row items-center gap-2">
              <TextInput
                accessibilityLabel={`Tarea ${index + 1}`}
                value={item}
                maxLength={maxText}
                placeholder="Nueva tarea"
                placeholderTextColor={colors.muted}
                selectionColor={colors.accent}
                onChangeText={(value) => setItem(index, value)}
                className="min-h-12 flex-1 rounded-2xl bg-raised px-4 text-base text-ink"
              />
              <Pressable
                accessibilityRole="button"
                accessibilityLabel={`Eliminar tarea ${index + 1}`}
                hitSlop={4}
                onPress={() =>
                  onChange((c) => ({ ...c, items: c.items.filter((_, i) => i !== index) }))
                }
                className="h-10 w-10 items-center justify-center"
              >
                <Icon name="close" size={20} />
              </Pressable>
            </View>
          ))}
          {checklist.items.length < maxItems && (
            <Button
              title="Añadir tarea"
              variant="outline"
              icon="plus"
              compact
              onPress={() => onChange((c) => ({ ...c, items: [...c.items, ""] }))}
            />
          )}
        </View>
        {error && <FieldError>{error}</FieldError>}
        <Button title="Eliminar checklist" variant="danger" compact onPress={onRemove} />
      </Card>
    </Section>
  );
}
