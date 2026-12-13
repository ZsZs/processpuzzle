import { FormControl, FormGroup } from '@angular/forms';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BaseEntityAttrDescriptor, BASE_ENTITY_FACADE_REGISTRY, FormControlType } from '@processpuzzle/base-entity';
import { NGXLogger } from '@processpuzzle/util';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { Document } from '../../domain/base-document';
import { DOCUMENT_ENTITY_NAME } from '../../domain/document-entity-names';
import { DocumentReferenceComponent } from './document-reference.component';

describe('DocumentReferenceComponent', () => {
  let fixture: ComponentFixture<DocumentReferenceComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DocumentReferenceComponent],
      providers: [
        { provide: NGXLogger, useValue: { error: vi.fn() } },
        provideRouter([]),
        provideTranslocoTesting({ translations: {} }),
        { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: {} },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(DocumentReferenceComponent);
    const descriptor = new BaseEntityAttrDescriptor('noticeOfRace', FormControlType.FOREIGN_KEY, 'Notice of race');
    descriptor.linkedEntityType = DOCUMENT_ENTITY_NAME;
    fixture.componentRef.setInput('config', descriptor);
    fixture.componentRef.setInput('entity', new Document('race-id'));
    fixture.componentRef.setInput('entityName', 'Race');
    fixture.componentRef.setInput('value', null);
    fixture.componentInstance.formGroup = new FormGroup({ noticeOfRace: new FormControl(null) });
    fixture.detectChanges();
  });

  it('keeps the reference field label and always offers document selection', () => {
    expect(fixture.nativeElement.querySelector('mat-label')?.textContent.trim()).toBe('Notice of race');
    expect(fixture.nativeElement.querySelector('.document-reference-select-button')?.textContent).toContain('Select Document');
  });

  it('stretches its field wrapper to the available column width', () => {
    expect(getComputedStyle(fixture.nativeElement.querySelector('.document-reference-control')).width).toBe('100%');
  });
});