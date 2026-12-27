/*
 * Public API Surface of @processpuzzle/base-ai
 */

export {
  BASE_AI_TRANSLATION_SOURCE,
  BASE_AI_TRANSLOCO_SCOPE,
  ENTITY_ENROLLMENT_I18N_KEY,
  ASSISTANT_I18N_SCOPE,
  ENTITY_ENROLLMENT_I18N_SCOPE,
  RECOGNITION_CAMERA_I18N_SCOPE,
  RECOGNITION_PROFILE_I18N_SCOPE,
} from './lib/base-ai.i18n';
export { AuthoringAssistService } from './lib/domain/assist/authoring-assist.service';
export { MATCHING_DEFAULTS, RECOGNITION_PROFILE_ENTITY_NAME, RecognitionProfile } from './lib/domain/profile/recognition-profile';
export { DETECTOR_CLASSES, createRecognitionProfileDescriptor } from './lib/domain/profile/recognition-profile.descriptors';
export { RecognitionProfileMapper } from './lib/domain/profile/recognition-profile.mapper';
export { RecognitionProfileService } from './lib/domain/profile/recognition-profile.service';
export { RecognitionProfileStore } from './lib/domain/profile/recognition-profile.store';
export { ProfiledEntityRegistry } from './lib/domain/profile/profiled-entity.registry';
export { type Enrollment, type EnrollmentPhoto, type EnrollmentPhotoStatus, type EnrollmentStatus } from './lib/domain/enrollment/enrollment';
export { EnrollmentService } from './lib/domain/enrollment/enrollment.service';
export {
  RECOGNITION_FRAME_TYPES,
  RECOGNITION_MAX_FRAMES,
  type MediaUploadSlot,
  type Recognition,
  type RecognitionCandidate,
  type RecognitionOutcome,
  type RecognitionStatus,
} from './lib/domain/recognition/recognition';
export { RECOGNITION_MAX_POLLS, RECOGNITION_POLL_MS, RecognitionService } from './lib/domain/recognition/recognition.service';
export { RecognitionCameraComponent, type RecognitionCandidateOption, type RecognitionHit, type RecognitionShot } from './lib/feature/recognition/recognition-camera.component';
export { RecognitionProfileFacade } from './lib/feature/profile/recognition-profile.facade';
export { ENTITY_ENROLLMENT_TAB, ENTITY_ENROLLMENT_TAB_SEGMENT } from './lib/feature/enrollment/entity-enrollment-tab';
export { ENROLLMENT_MAX_POLLS, ENROLLMENT_POLL_MS, EntityEnrollmentTabComponent } from './lib/feature/enrollment/entity-enrollment-tab.component';
export { EntityEnrollmentTabContributor, provideEntityEnrollmentTab } from './lib/feature/enrollment/entity-enrollment-tab.contributor';
export { BASE_AI_ASSIST_PROVIDERS, BASE_AI_ENTITY_FACADES, BASE_AI_FACADE_PROVIDERS } from './lib/base-ai.providers';
export { BASE_AI_ROUTES } from './lib/base-ai.routes';

export { AssistantPanelComponent } from './lib/feature/assistant/assistant-panel.component';
export { AssistantPanelFacade, type AssistantLine } from './lib/feature/assistant/assistant-panel.facade';
export { AssistantService, AssistantTurnError, type AssistantDeltaListener, type AssistantFailureKind } from './lib/domain/assistant/assistant.service';
export { parseAssistantEvents, parseCompleteAssistantEvents, type AssistantEvent, type AssistantEventName, type AssistantTurn } from './lib/domain/assistant/assistant-turn';
