import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { BaseFormNavigatorSingletonStore } from './base-form-navigator.store';

/**
 * Starts a routing request for a URL that names a context object still to choose, such as `race/unknown/registration/list`,
 * and sends the user to the list that offers it. The request then carries the navigation through the choice (see
 * `BaseFormNavigatorSingletonStore.chooseRoutingContext`). A URL with no `unknown` segment passes untouched.
 */
export const routingRequestGuard: CanActivateFn = (_route, state) => {
  const router = inject(Router);
  // The URL as it was asked for: `state.url` is the one after redirects, where a host's default redirect has already added its own segments.
  const asked = router.getCurrentNavigation()?.initialUrl.toString() ?? state.url;
  const listUrl = inject(BaseFormNavigatorSingletonStore).beginRoutingRequest(asked);
  return listUrl === undefined ? true : router.parseUrl(listUrl);
};
