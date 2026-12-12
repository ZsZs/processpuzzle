import { MatSnackBar } from '@angular/material/snack-bar';
import { TestBed } from '@angular/core/testing';
import { BaseEntityAttrDescriptor, BaseEntityDescriptor, ENTITY_STATE_CONTROL, FormControlType, type PendingEntityStateTransition } from '@processpuzzle/base-entity';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';
import { GovernedEntityRegistry } from '../../domain/definition/governed-entity.registry';
import { StateMachineDefinitionMapper } from '../../domain/definition/state-machine-definition.mapper';
import { STATE_MACHINE_DEFINITION_DTO } from '../../domain/definition/test-state-machine-definition';
import type { TransitionResult } from '../../domain/operation/entity-object-state';
import { EntityObjectStateService } from '../../domain/operation/entity-object-state.service';
import { EntityStateControlComponent } from './entity-state-control.component';
import { BaseStateEntityStateControl, provideEntityStateControl } from './entity-state-control.provider';

function descriptorOf(entityName: string): BaseEntityDescriptor {
  return new BaseEntityDescriptor({ entityName, attrDescriptors: [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name', undefined, true)] });
}

describe('BaseStateEntityStateControl', () => {
  const machine = new StateMachineDefinitionMapper().fromDto(STATE_MACHINE_DEFINITION_DTO);

  function setup(machineFor: (entityName: string | undefined) => Promise<unknown>, fireTransition = vi.fn(() => of<TransitionResult>({ success: true, previousStateKey: 'DRAFT', newStateKey: 'DELIVERED', executedActions: [] }))) {
    const snackBar = { open: vi.fn() };
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideTranslocoTesting({ translations: {} }),
        { provide: GovernedEntityRegistry, useValue: { machineFor: vi.fn(machineFor) } },
        { provide: EntityObjectStateService, useValue: { fireTransition } },
        { provide: MatSnackBar, useValue: snackBar },
        ...provideEntityStateControl(),
      ],
    });
    return { stateControl: TestBed.inject(BaseStateEntityStateControl), fireTransition, snackBar };
  }

  it("names the machine's state attribute for a governed entity", async () => {
    const { stateControl } = setup(async (name) => (name === 'Order' ? machine : undefined));

    expect(await stateControl.stateAttributeOf(descriptorOf('Order'))).toBe('status');
  });

  it('answers undefined for an entity no machine governs — the usual answer', async () => {
    const { stateControl } = setup(async () => undefined);

    expect(await stateControl.stateAttributeOf(descriptorOf('Order Line'))).toBeUndefined();
  });

  it('answers undefined for a machine that names no state attribute', async () => {
    const { stateControl } = setup(async () => ({ ...machine, stateAttributeKey: '' }));

    expect(await stateControl.stateAttributeOf(descriptorOf('Order'))).toBeUndefined();
  });

  it('renders the attribute with EntityStateControlComponent', () => {
    expect(setup(async () => undefined).stateControl.component).toBe(EntityStateControlComponent);
  });

  it('fires the staged trigger through its machine and reports success', async () => {
    const objectId = 'object-1';
    const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'confirm', targetStateKey: 'DELIVERED' };
    const { stateControl, fireTransition, snackBar } = setup(async () => machine);

    await expect(stateControl.fireTransition('Order', objectId, transition, 8)).resolves.toBe(true);

    expect(fireTransition).toHaveBeenCalledWith(machine.entityName, objectId, 'confirm', 8);
    expect(snackBar.open).toHaveBeenCalled();
  });

  it('keeps the form open when the machine refuses a staged trigger', async () => {
    const transition: PendingEntityStateTransition = { kind: 'STATE_TRANSITION', triggerKey: 'confirm', targetStateKey: 'DELIVERED' };
    const { stateControl, snackBar } = setup(async () => machine, vi.fn(() => of<TransitionResult>({ success: false, previousStateKey: 'DRAFT', rejectionReason: 'guard failed', executedActions: [] })));

    await expect(stateControl.fireTransition('Order', 'object-1', transition, 8)).resolves.toBe(false);

    expect(snackBar.open).toHaveBeenCalled();
  });

  it('registers itself as ENTITY_STATE_CONTROL', () => {
    setup(async () => undefined);

    expect(TestBed.inject(ENTITY_STATE_CONTROL)).toBe(TestBed.inject(BaseStateEntityStateControl));
  });
});
