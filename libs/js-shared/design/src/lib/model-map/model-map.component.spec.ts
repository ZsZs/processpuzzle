import { ComponentFixture } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { setUpTranslocoTestBed } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ModelMapCanvasComponent } from './model-map-canvas.component';
import { MODEL_MAP_LAYOUT_STORE, ModelMapLayoutStore } from './model-map-layout.store';
import { ModelMapComponent } from './model-map.component';
import { ModelMap, ModelReferenceService } from './model-reference.service';

const node = (kind: string, key: string, label = key) => ({ id: `${kind}:${key}`, kind, key, label });
const MAP: ModelMap = {
  nodes: [node('entity', 'order', 'Order'), node('entity', 'customer', 'Customer'), node('rule', 'r1', 'Total')],
  edges: [
    { id: 'rule:r1|context|entity:order', source: 'rule:r1', target: 'entity:order', relation: 'context' },
    { id: 'entity:order|references|entity:customer', source: 'entity:order', target: 'entity:customer', relation: 'references' },
  ],
  unresolvedEdges: 2,
  failedContributors: 0,
};

describe('ModelMapComponent', () => {
  let fixture: ComponentFixture<ModelMapComponent>;
  let store: ModelMapLayoutStore;

  const setUp = async (map: ModelMap) => {
    store = { load: vi.fn().mockResolvedValue({}), save: vi.fn().mockResolvedValue(undefined), clear: vi.fn().mockResolvedValue(undefined) };
    fixture = (
      await setUpTranslocoTestBed(
        ModelMapComponent,
        { translations: { en: {} } },
        {
          providers: [provideRouter([]), { provide: ModelReferenceService, useValue: { collect: () => Promise.resolve(map) } }, { provide: MODEL_MAP_LAYOUT_STORE, useValue: store }],
        },
      )
    ).fixture;
    await fixture.whenStable();
    fixture.detectChanges();
  };
  const canvas = () => fixture.debugElement.query(By.directive(ModelMapCanvasComponent)).componentInstance as ModelMapCanvasComponent;
  const query = (testId: string) => fixture.debugElement.query(By.css(`[data-testid="${testId}"]`));

  describe('with a model', () => {
    beforeEach(() => setUp(MAP));

    it('draws every element and relation on the canvas', () => {
      expect(canvas().nodes().map((n) => n.id)).toEqual(['entity:order', 'entity:customer', 'rule:r1']);
      expect(canvas().edges()).toHaveLength(2);
      expect(query('model-map-loading')).toBeNull();
    });

    it('offers a toggle only for the kinds the model has', () => {
      expect(query('modeler-kind-entity')).not.toBeNull();
      expect(query('modeler-kind-rule')).not.toBeNull();
      expect(query('modeler-kind-event')).toBeNull();
    });

    it('takes a hidden kind, and the edges that lose an end, off the canvas', () => {
      query('modeler-kind-rule').nativeElement.querySelector('input').click();
      fixture.detectChanges();

      expect(canvas().nodes().map((n) => n.id)).toEqual(['entity:order', 'entity:customer']);
      expect(canvas().edges().map((e) => e.id)).toEqual(['entity:order|references|entity:customer']);
    });

    it('focuses on an element and what it touches when one is selected and focused', () => {
      canvas().elementSelected.emit('entity:customer');
      fixture.detectChanges();
      query('model-map-focus').nativeElement.click();
      fixture.detectChanges();

      expect(canvas().nodes().map((n) => n.id)).toEqual(['entity:order', 'entity:customer']);
      expect(query('modeler-focus')).not.toBeNull();
    });

    it('shows what the selected element is', () => {
      canvas().elementSelected.emit('rule:r1');
      fixture.detectChanges();

      expect(query('model-map-selected').nativeElement.textContent).toContain('Total');
    });

    it('saves the positions the user dragged nodes to, and nothing the user did not move', async () => {
      canvas().positionsChanged.emit(new Map([['entity:order', { x: 10, y: 20 }]]));
      query('model-map-save').nativeElement.click();
      await fixture.whenStable();

      expect(store.save).toHaveBeenCalledWith('all', { 'entity:order': { x: 10, y: 20 } });
    });

    it('says so when the arrangement could not be saved', async () => {
      (store.save as ReturnType<typeof vi.fn>).mockRejectedValue(new Error('403'));
      query('model-map-save').nativeElement.click();
      await fixture.whenStable();
      fixture.detectChanges();

      expect(query('model-map-status').nativeElement.textContent).toContain('save_failed');
    });

    it('clears the saved arrangement and lays out afresh on reset', async () => {
      query('model-map-reset').nativeElement.click();
      await fixture.whenStable();

      expect(store.clear).toHaveBeenCalledWith('all');
    });

    it('reports references it had to hide', () => {
      expect(query('model-map-status').nativeElement.textContent).toContain('2');
    });
  });

  describe('with an empty model', () => {
    beforeEach(() => setUp({ nodes: [], edges: [], unresolvedEdges: 0, failedContributors: 0 }));

    it('says there is nothing to show', () => {
      expect(query('model-map-empty')).not.toBeNull();
    });
  });
});
