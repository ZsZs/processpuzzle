import en from '../assets/i18n/base_replay/en.json';

function flatten(translations: object, prefix: string): Record<string, string> {
  return Object.fromEntries(
    Object.entries(translations).flatMap(([key, value]) =>
      typeof value === 'object' && value !== null ? Object.entries(flatten(value, `${prefix}.${key}`)) : [[`${prefix}.${key}`, String(value)]],
    ),
  );
}

/** The library's real English translations as flat dotted keys, so a spec that checks what a component says also checks that the key exists. */
export function replayTranslations(): Record<string, Record<string, string>> {
  return { en: flatten(en, 'base_replay') };
}
