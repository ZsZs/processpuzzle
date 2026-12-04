import { WidgetRegistration } from '../widget-registry/widget-registry.token';
import { VideoPlayerComponent } from './video-player.component';

export const VIDEO_PLAYER_WIDGET = 'video-player';

/**
 * Plays a video an entity row holds. Which rows it reads is set by its props, so the same widget serves any entity with
 * an ARTIFACT attribute: a designer names the entity, the query that selects the row, and the attribute.
 */
export const VIDEO_PLAYER_WIDGET_REGISTRATION: WidgetRegistration = {
  type: VIDEO_PLAYER_WIDGET,
  component: VideoPlayerComponent,
  definition: {
    name: 'Video player',
    translocoId: 'base_widget.video_player.name',
    description: 'Plays a video from an entity row or a direct source in the application language, beside its associated text.',
    category: 'Content',
    icon: 'smart_display',
    propsSchema: {
      type: 'object',
      properties: {
        entityName: {
          type: 'string',
          title: 'Entity name',
          description: 'The entity whose rows are read, by its definition code.',
        },
        query: {
          type: 'string',
          title: 'Query',
          description: 'An RSQL query that selects the row, such as name==entity-designer.',
        },
        attribute: {
          type: 'string',
          title: 'Video attribute',
          description: 'The ARTIFACT attribute that holds the video.',
        },
        textAttribute: {
          type: 'string',
          title: 'Text attribute',
          description: 'A text attribute shown beneath the video. Nothing is shown when left empty.',
        },
        directSource: {
          type: 'boolean',
          title: 'Use direct source',
          description: 'Use the supplied source URL and text instead of loading an entity row.',
        },
        sourceUri: {
          type: 'string',
          title: 'Video source URL',
          description: 'The video URL to play when using a direct source.',
        },
        sourceText: {
          type: 'string',
          title: 'Source text',
          description: 'Text shown beneath the video when using a direct source.',
        },
        sourceLoading: {
          type: 'boolean',
          title: 'Source loading',
          description: 'Show the loading state while the direct source is being resolved.',
        },
      },
      required: ['entityName', 'query', 'attribute'],
      additionalProperties: false,
    },
  },
};
