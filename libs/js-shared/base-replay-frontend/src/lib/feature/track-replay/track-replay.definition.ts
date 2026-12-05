import type { WidgetDescription } from '@processpuzzle/widgets';

const text = (title: string, description: string) => ({ type: 'string', title, description });
const source = (title: string, properties: Record<string, object>) => ({
  type: 'object',
  title,
  properties: {
    entity: text('Entity', 'Code of the entity definition whose objects to read.'),
    query: text('Query', 'An RSQL filter; {scope} is replaced by the scope prop, for example raceId=={scope}.'),
    ...properties,
  },
  additionalProperties: false,
});
const collection = (title: string, description: string) => ({ type: 'array', title, description, items: { type: 'object' } });

/**
 * The description of the `track-replay` widget: its props, its ports and where it sits in the palette. Pure data, with
 * no import that survives compilation, so a script can read it to produce the catalogue's seed copy.
 */
export const TRACK_REPLAY_DEFINITION: WidgetDescription = {
  name: 'Track replay',
  translocoId: 'base_replay.widgets.track_replay',
  description: 'Objects moving along their traced paths, replayed with a clock, a timeline of events and the course drawn under them.',
  category: 'Content',
  icon: 'play_circle',
  propsSchema: {
    type: 'object',
    properties: {
      loader: text('Loader', 'entities reads base-entity objects through the sources below; any other value names a scene loader the application registered.'),
      scope: text('Scope', 'Replaces {scope} in the sources’ queries; usually bound to the id of the race, trip or shift.'),
      frame: { type: 'string', enum: ['geo', 'planar'], title: 'Frame', description: 'geo reads latitude and longitude; planar reads x and y in metres. geo when left empty.' },
      actorSource: source('Actor source', {
        id: text('Id attribute', 'Defaults to id.'),
        label: text('Label attribute', 'Defaults to label.'),
        color: text('Color attribute', 'Defaults to color.'),
        glyph: text('Glyph attribute', 'Names the actor shape; defaults to glyph.'),
        points: text('Points attribute', 'The timed positions, as an array of points or as parallel arrays; defaults to points.'),
      }),
      featureSource: source('Feature source', {
        id: text('Id attribute', 'Defaults to id.'),
        label: text('Label attribute', 'Defaults to label.'),
        kind: text('Kind attribute', 'point, line or polygon; defaults to kind.'),
        fixedKind: { type: 'string', enum: ['point', 'line', 'polygon'], title: 'Fixed kind', description: 'Used when the objects carry no kind of their own.' },
        points: text('Positions attribute', 'One position or an array of them; defaults to points.'),
        color: text('Color attribute', 'Defaults to color.'),
        validFrom: text('Valid-from attribute', 'Shown only from this time on; defaults to validFrom.'),
        validTo: text('Valid-to attribute', 'Shown only until this time; defaults to validTo.'),
      }),
      seriesSource: source('Series source', {
        t: text('Time attribute', 'Defaults to t.'),
        direction: text('Direction attribute', 'Degrees clockwise from north; defaults to direction.'),
        magnitude: text('Magnitude attribute', 'Defaults to magnitude.'),
        group: text('Group attribute', 'Splits the samples into several series; one series when empty.'),
        convention: { type: 'string', enum: ['from', 'to'], title: 'Convention', description: 'Whether the direction is where the quantity comes from (wind) or goes to (current); to when empty.' },
        label: text('Label', 'Shown for a single series.'),
      }),
      eventSource: source('Event source', {
        id: text('Id attribute', 'Defaults to id.'),
        t: text('Time attribute', 'Defaults to t.'),
        endT: text('End time attribute', 'Defaults to endT.'),
        kind: text('Kind attribute', 'Defaults to kind.'),
        label: text('Label attribute', 'Defaults to label.'),
        actorIds: text('Actors attribute', 'The ids of the actors involved; defaults to actorIds.'),
        severity: text('Severity attribute', 'info, warning or error; defaults to severity.'),
      }),
      actors: collection('Actors', 'Objects bound by the page, used instead of querying the actor source.'),
      features: collection('Features', 'Objects bound by the page, used instead of querying the feature source.'),
      series: collection('Series samples', 'Objects bound by the page, used instead of querying the series source.'),
      events: collection('Events', 'Objects bound by the page, used instead of querying the event source.'),
      orientation: {
        type: 'string',
        enum: ['north-up', 'fixed', 'series'],
        title: 'Orientation',
        description: 'What points up: north, a fixed bearing, or where a series’ quantity comes from (wind-up). north-up when left empty.',
      },
      orientationSeries: text('Orientation series', 'Id of the series that orientation and the direction arrow use; the first series when left empty.'),
      orientationAngle: { type: 'number', title: 'Orientation angle', description: 'The bearing that points up when the orientation is fixed.' },
      trailSeconds: { type: 'number', title: 'Trail length', description: 'Seconds of path drawn behind each actor; 60 when left empty, 0 for none.' },
      speeds: {
        type: 'array',
        title: 'Speeds',
        description: 'The playback speeds offered, as multiples of real time; 1, 5, 15, 30 and 60 when left empty.',
        items: { type: 'string' },
      },
      initialSpeed: { type: 'number', title: 'First speed', description: 'The playback speed at the start; 15 when left empty.' },
      layers: {
        type: 'array',
        title: 'Layers',
        description: 'The layers to draw, from features, trails, actors, labels and direction, plus any an application added; all when left empty.',
        items: { type: 'string' },
      },
      eventLeadSeconds: { type: 'number', title: 'Event lead', description: 'Selecting an event seeks to this many seconds before it; 10 when left empty.' },
      height: text('Height', 'A CSS length such as 640px; 480px when left empty.'),
      background: {
        type: 'string',
        enum: ['none', 'tiles'],
        title: 'Background',
        description: 'none draws the course alone; tiles draws a map under it, for a geo frame. none when left empty.',
      },
      tileUrl: text('Tile URL', 'A tile address template with {z}, {x} and {y}; the OpenStreetMap server when left empty, which is for development only.'),
      tileAttribution: text('Tile attribution', 'The credit the tile provider requires, shown on the map; the OpenStreetMap credit when left empty.'),
      seekTo: text('Seek to', 'A time to jump to, as epoch milliseconds or an ISO date-time; usually bound.'),
      highlight: { type: 'array', title: 'Highlight', description: 'Ids of the actors to highlight; usually bound.', items: { type: 'string' } },
    },
    additionalProperties: false,
  },
  inputPorts: [
    { name: 'scope', type: 'STRING', required: false, description: 'The race, trip or shift to replay; replaces {scope} in the sources’ queries.' },
    { name: 'actors', type: 'ENTITY_COLLECTION', required: false, description: 'The moving objects, one per object, each with its timed positions.' },
    { name: 'features', type: 'ENTITY_COLLECTION', required: false, description: 'The static or time-bounded points, lines and areas drawn under the actors.' },
    { name: 'series', type: 'ENTITY_COLLECTION', required: false, description: 'Samples of a direction over time, one object per sample.' },
    { name: 'events', type: 'ENTITY_COLLECTION', required: false, description: 'The timed events shown on the timeline.' },
    { name: 'seekTo', type: 'STRING', required: false, description: 'A time to jump to.' },
    { name: 'highlight', type: 'ARRAY', required: false, description: 'Ids of the actors to highlight.' },
  ],
  outputPorts: [
    { name: 'actorSelected', type: 'STRING', description: 'Id of the actor the visitor clicked.' },
    { name: 'eventSelected', type: 'OBJECT', description: 'The timeline event the visitor clicked: its id, time, kind, label, actors and severity.' },
    { name: 'timeChanged', type: 'NUMBER', description: 'The replay time in epoch milliseconds, after a pause or a seek; never once per frame.' },
  ],
};
