import { inject } from '@angular/core';
import { CanActivateFn } from '@angular/router';
import { WorkingContextService } from './working-context.service';
import { CONTEXT_OBJECTS_ROUTE_DATA_KEY, UNKNOWN_CONTEXT_OBJECT_ID } from './working-context.url';

/**
 * Makes the context objects a route names in its URL the active ones, outermost first: `race/<id>/lap/<id>/analyse`
 * activates the race and then the lap of that race. An id that does not load is forgotten, and the route still opens,
 * as it does without a context. A placeholder still `unknown` names nothing, and a row context whose owner did not
 * load is left alone rather than attached to the wrong owner.
 */
export const contextObjectsGuard: CanActivateFn = async (route) => {
  const service = inject(WorkingContextService);
  const objects = (route.routeConfig?.data?.[CONTEXT_OBJECTS_ROUTE_DATA_KEY] ?? {}) as Record<string, string>;
  const loaded = new Map<string, string>();

  for (const [param, name] of Object.entries(objects)) {
    const id = route.params[param];
    if (typeof id !== 'string' || id === UNKNOWN_CONTEXT_OBJECT_ID) continue;

    const definition = service.definitions().find((candidate) => candidate.name === name);
    const scope = definition?.row ? loaded.get(definition.parent ?? '') : undefined;
    if (definition?.row && scope === undefined) continue;

    if (await service.load(name, id)) {
      service.remember(name, id, scope);
      loaded.set(name, id);
    } else {
      service.forget(name, id, scope);
    }
  }
  return true;
};
