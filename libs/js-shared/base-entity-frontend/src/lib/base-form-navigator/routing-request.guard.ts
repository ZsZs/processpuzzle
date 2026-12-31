import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { WorkingContextService } from '../working-context/working-context.service';
import { BaseFormNavigatorSingletonStore } from './base-form-navigator.store';

/**
 * Starts a routing request for a URL that names a context object still to choose, such as `race/unknown/registration/list`. Each open
 * object is first filled from what was remembered for it, in order; the user is sent to the list that offers the first one nothing was
 * remembered for, or straight to the URL asked for once every object is filled. The request then carries the navigation through the
 * choice (see `BaseFormNavigatorSingletonStore.chooseRoutingContext`). A URL with no `unknown` segment passes untouched.
 */
export const routingRequestGuard: CanActivateFn = async (_route, state) => {
  const router = inject(Router);
  // The URL as it was asked for: `state.url` is the one after redirects, where a host's default redirect has already added its own segments.
  const asked = router.currentNavigation()?.initialUrl.toString() ?? state.url;
  const listUrl = inject(BaseFormNavigatorSingletonStore).beginRoutingRequest(asked);
  if (listUrl === undefined) return true;
  const url = (await inject(WorkingContextService).resolveRememberedRequest()) ?? listUrl;
  return router.parseUrl(url);
};
