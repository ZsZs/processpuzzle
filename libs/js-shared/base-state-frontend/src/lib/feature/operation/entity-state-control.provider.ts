import { inject, Injectable, Provider } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { provideTranslocoScope, TranslocoService } from '@jsverse/transloco';
import { ENTITY_STATE_ACTIONS, ENTITY_STATE_CONTROL, type BaseEntityDescriptor, type EntityStateControl, type PendingEntityStateTransition } from '@processpuzzle/base-entity';
import { httpErrorMessage } from '@processpuzzle/util';
import { firstValueFrom } from 'rxjs';
import { BASE_STATE_TRANSLOCO_SCOPE, ENTITY_STATE_CONTROL_I18N_SCOPE } from '../../base-state.i18n';
import { GovernedEntityRegistry } from '../../domain/definition/governed-entity.registry';
import type { StateMachineDefinition } from '../../domain/definition/state-machine-definition';
import { EntityObjectStateService } from '../../domain/operation/entity-object-state.service';
import { BaseStateEntityStateActions } from './entity-state-actions.provider';
import { EntityStateControlComponent } from './entity-state-control.component';

/**
 * base-state's answer to base-entity's `ENTITY_STATE_CONTROL`: the attribute a machine governs is its
 * `stateAttributeKey`, and it is rendered by {@link EntityStateControlComponent}.
 */
@Injectable({ providedIn: 'root' })
export class BaseStateEntityStateControl implements EntityStateControl {
  readonly component = EntityStateControlComponent;
  private readonly governed = inject(GovernedEntityRegistry);
  private readonly objectStates = inject(EntityObjectStateService);
  private readonly snackBar = inject(MatSnackBar);
  private readonly transloco = inject(TranslocoService);

  async stateAttributeOf(descriptor: BaseEntityDescriptor): Promise<string | undefined> {
    return (await this.governed.machineFor(descriptor.entityName))?.stateAttributeKey || undefined;
  }

  async fireTransition(entityName: string, objectId: string, transition: PendingEntityStateTransition, version: number): Promise<boolean> {
    try {
      const machine = await this.governed.machineFor(entityName);
      if (!machine) return false;
      const result = await firstValueFrom(this.objectStates.fireTransition(machine.entityName, objectId, transition.triggerKey, version));
      const message = result.success
        ? this.transloco.translate(`${ENTITY_STATE_CONTROL_I18N_SCOPE}.fired`, { state: this.stateLabel(machine, result.newStateKey ?? transition.targetStateKey) })
        : this.transloco.translate(`${ENTITY_STATE_CONTROL_I18N_SCOPE}.rejected`, { reason: result.rejectionReason ?? '' });
      this.snackBar.open(message, undefined, { duration: 4000 });
      return result.success;
    } catch (error) {
      this.snackBar.open(this.transloco.translate(`${ENTITY_STATE_CONTROL_I18N_SCOPE}.rejected`, { reason: httpErrorMessage(error) }), undefined, { duration: 4000 });
      return false;
    }
  }

  private stateLabel(machine: StateMachineDefinition, stateKey: string): string {
    return machine.states.find((state) => state.key === stateKey)?.name || stateKey;
  }
}

/**
 * Registers the STATE form control for the whole application, beside `provideEntityStateMachineTab()`. The
 * transloco scope is registered here too, for the reason given there: the control renders on the governed
 * entity's route, which does not register `base_state`.
 */
export function provideEntityStateControl(): Provider[] {
  return [
    { provide: ENTITY_STATE_CONTROL, useExisting: BaseStateEntityStateControl },
    // The same wiring serves the working context: where the active entity is, and what it can do next.
    { provide: ENTITY_STATE_ACTIONS, useExisting: BaseStateEntityStateActions },
    provideTranslocoScope({ scope: BASE_STATE_TRANSLOCO_SCOPE, alias: BASE_STATE_TRANSLOCO_SCOPE }),
  ];
}
