import { MODEL_ELEMENT_KINDS } from '@processpuzzle/util';

/** The element kinds the map presents, in the order its filter bar lists them. */
export const MODEL_MAP_KINDS: readonly string[] = [
  MODEL_ELEMENT_KINDS.entity,
  MODEL_ELEMENT_KINDS.rule,
  MODEL_ELEMENT_KINDS.stateMachine,
  MODEL_ELEMENT_KINDS.event,
  MODEL_ELEMENT_KINDS.workflow,
  MODEL_ELEMENT_KINDS.document,
  MODEL_ELEMENT_KINDS.widget,
];

/** The relations the contributors emit; any other is drawn with its own text. */
export const MODEL_MAP_RELATIONS: readonly string[] = ['embeds', 'references', 'context', 'extends', 'governs', 'raised by', 'carries', 'started by', 'throws', 'catches', 'works on', 'uses'];

const KIND_COLORS: Record<string, string> = {
  [MODEL_ELEMENT_KINDS.entity]: '#1976d2',
  [MODEL_ELEMENT_KINDS.rule]: '#ef6c00',
  [MODEL_ELEMENT_KINDS.stateMachine]: '#2e7d32',
  [MODEL_ELEMENT_KINDS.event]: '#7b1fa2',
  [MODEL_ELEMENT_KINDS.workflow]: '#00838f',
  [MODEL_ELEMENT_KINDS.document]: '#6d4c41',
  [MODEL_ELEMENT_KINDS.widget]: '#546e7a',
};

const FALLBACK_COLOR = '#757575';

export function kindColor(kind: string): string {
  return KIND_COLORS[kind] ?? FALLBACK_COLOR;
}

/**
 * Where the designer edits each kind of element. The section only — the definition's own page is addressed
 * by a path each branch derives from its entity name, which this map must not repeat.
 */
const KIND_SECTIONS: Record<string, string> = {
  [MODEL_ELEMENT_KINDS.entity]: 'entities',
  [MODEL_ELEMENT_KINDS.rule]: 'base-rule',
  [MODEL_ELEMENT_KINDS.stateMachine]: 'states',
  [MODEL_ELEMENT_KINDS.event]: 'events',
  [MODEL_ELEMENT_KINDS.workflow]: 'workflows',
  [MODEL_ELEMENT_KINDS.document]: 'document',
  [MODEL_ELEMENT_KINDS.widget]: 'application',
};

export function kindDesignerSection(kind: string): string | undefined {
  return KIND_SECTIONS[kind];
}
