import { TRANSLOCO_SCOPE, provideTranslocoScope } from '@jsverse/transloco';
import { ComponentFixture } from '@angular/core/testing';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { AssistantService } from '../../domain/assistant/assistant.service';
import { AssistantPanelComponent } from './assistant-panel.component';

/**
 * The panel reads its words in the scope its host gives it. A host outside the design assistant (the SailRC Tactical
 * Advisor) provides its own scope; the panel must not put a scope of its own in front of it, or its words are looked
 * up in the wrong translations and shown as raw keys.
 */
describe('AssistantPanelComponent in a host with its own translation scope', () => {
  let fixture: ComponentFixture<AssistantPanelComponent>;

  beforeEach(async () => {
    const result = await setUpTranslocoTestBed(AssistantPanelComponent, { translations: { en: {} } }, {
      providers: [
        { provide: AssistantService, useValue: { turn: vi.fn() } },
        provideTranslocoScope({ scope: 'host', alias: 'host' }),
      ],
    });
    fixture = result.fixture;
    fixture.detectChanges();
  });

  afterEach(() => vi.clearAllMocks());

  it('reads its scopes from the host, without a scope of its own', () => {
    const scopes = JSON.stringify(fixture.debugElement.injector.get(TRANSLOCO_SCOPE));

    expect(scopes).toContain('host');
    expect(scopes).not.toContain('base_ai');
  });
});
