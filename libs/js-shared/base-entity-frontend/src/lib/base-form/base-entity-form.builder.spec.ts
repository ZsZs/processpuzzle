import { Component, inject, InjectionToken, signal, Signal, ViewChild } from '@angular/core';
import { BaseFormHostDirective } from './base-form-host.directive';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BaseEntityFormBuilder } from './base-entity-form.builder';
import { TestEntity } from '../test-entity';
import { FormArray, FormControl, FormBuilder, FormGroup, FormsModule, ReactiveFormsModule } from '@angular/forms';
import { AbstractAttrDescriptor, FormControlType } from '../base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from '../base-entity/base-entity-attr.descriptor';
import { BaseEntityDescriptor } from '../base-entity/base-entity.descriptor';
import { BASE_ENTITY_FACADE_REGISTRY } from '../base-entity-facade/base-entity-facade-registry';
import { TestEntityStore } from '../test-entity.store';
import { By } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { TestEntityService } from '../base-entity-service/test-entity.service';
import { FlexboxDescriptor, FlexDirection } from '../base-entity/flexboxDescriptor';
import { setupMockService } from '../../test-setup';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { NGXLogger } from '@processpuzzle/util';
import { provideLocaleDateAdapter } from './datepicker/locale-date.adapter';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { BaseFormControlComponent } from './base-form-control.component';
import { MatTooltip } from '@angular/material/tooltip';
import { TranslocoService } from '@jsverse/transloco';
import { ENTITY_STATE_CONTROL } from './state/entity-state-control';
import { ENTITY_CALCULATED_CONTROL } from './calculated/entity-calculated-control';
import { ENTITY_REFERENCE_CONTROLS } from './reference/entity-reference-control';

@Component({ selector: 'test-custom-control', template: `<span class="test-custom-control">custom</span>` })
class TestCustomControlComponent extends BaseFormControlComponent<TestEntity> {}

describe('BaseEntityFormBuilder', () => {
  @Component({
    selector: 'mock-container',
    imports: [BaseFormHostDirective, FormsModule, ReactiveFormsModule],
    template: `
      <form [formGroup]="form">
        <ng-template baseFormHost></ng-template>
      </form>
    `,
  })
  class MockFormContainerComponent {
    form!: FormGroup;
    private formBuilder = inject(FormBuilder);
    @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) formHost!: BaseFormHostDirective;

    constructor() {
      this.form = this.formBuilder.group({});
    }
  }

  const componentDescriptor = new BaseEntityAttrDescriptor('components', FormControlType.RELATED_ENTITIES);
  componentDescriptor.linkedEntityType = 'TestEntityComponent';

  const ownedComponentDescriptor = new BaseEntityAttrDescriptor('ownedComponents', FormControlType.COMPONENTS);
  ownedComponentDescriptor.linkedEntityType = 'TestEntityComponent';

  // `COMPONENTS` resolves the child's descriptor at first render and refuses to draw a containment list for
  // an entity that does not declare this one as its `componentParent`.
  const componentEntityFacade = new InjectionToken<unknown>('COMPONENT_ENTITY_FACADE');
  const componentEntityDescriptor = new BaseEntityDescriptor({
    attrDescriptors: [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, undefined, undefined, true)],
    entityName: 'TestEntityComponent',
    componentParent: 'Test Entity',
  });

  const embeddedComponentDescriptor = new BaseEntityAttrDescriptor('embeddedComponents', FormControlType.EMBEDDED_COMPONENTS);
  embeddedComponentDescriptor.linkedEntityType = 'EmbeddedComponent';

  // An embedded child is registered through a facade like any other; its store is what its own list and
  // form run on, and it reads the rows out of the containing entity's payload.
  const embeddedEntityFacade = new InjectionToken<unknown>('EMBEDDED_ENTITY_FACADE');
  const embeddedEntityStore = { entities: signal([]), load: () => undefined };
  const embeddedEntityDescriptor = new BaseEntityDescriptor({
    attrDescriptors: [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, undefined, undefined, true)],
    entityName: 'EmbeddedComponent',
    componentParent: 'Test Entity',
    isEmbedded: true,
  });

  const foreignKeyDescriptor = new BaseEntityAttrDescriptor('id', FormControlType.FOREIGN_KEY);
  foreignKeyDescriptor.linkedEntityType = 'TestEntityComponent';

  const lookupDescriptor = new BaseEntityAttrDescriptor('lookupValue', FormControlType.LOOKUP);
  lookupDescriptor.linkedEntityType = 'TestEntityLookup';

  const customDescriptor = new BaseEntityAttrDescriptor('custom', FormControlType.CUSTOM);
  customDescriptor.component = TestCustomControlComponent;

  const descriptors: AbstractAttrDescriptor[] = [
    new FlexboxDescriptor(
      [
        foreignKeyDescriptor,
        new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX),
        new BaseEntityAttrDescriptor('description', FormControlType.TEXTAREA),
        new BaseEntityAttrDescriptor('boolean', FormControlType.CHECKBOX),
        new BaseEntityAttrDescriptor('date', FormControlType.DATE),
        new BaseEntityAttrDescriptor('selectable', FormControlType.RADIO),
        new BaseEntityAttrDescriptor('enumValue', FormControlType.DROPDOWN),
        lookupDescriptor,
        componentDescriptor,
        ownedComponentDescriptor,
        embeddedComponentDescriptor,
        customDescriptor,
      ],
      FlexDirection.CONTAINER,
    ),
  ];
  const testEntity: Signal<TestEntity> = signal(new TestEntity());
  let store: InstanceType<typeof TestEntityStore>;
  let component: MockFormContainerComponent;
  let fixture: ComponentFixture<MockFormContainerComponent>;
  let formBuilder: BaseEntityFormBuilder<TestEntity>;

  beforeEach(() => {
    const mockService = setupMockService();
    TestBed.configureTestingModule({
      imports: [BaseFormHostDirective, MockFormContainerComponent],
      providers: [
        BaseEntityFormBuilder,
        provideHttpClient(),
        { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
        provideLocaleDateAdapter(),
        provideRouter([]),
        provideTranslocoTesting({ translations: {} }),
        TestEntityStore,
        { provide: TestEntityService, useValue: mockService },
        { provide: componentEntityFacade, useValue: { descriptor: componentEntityDescriptor } },
        { provide: embeddedEntityFacade, useValue: { descriptor: embeddedEntityDescriptor, store: embeddedEntityStore } },
        { provide: BASE_ENTITY_FACADE_REGISTRY, useValue: { TestEntityComponent: componentEntityFacade, EmbeddedComponent: embeddedEntityFacade } },
      ],
    }).compileComponents();

    fixture = TestBed.createComponent(MockFormContainerComponent);
    component = fixture.componentInstance;
    formBuilder = TestBed.inject(BaseEntityFormBuilder) as unknown as BaseEntityFormBuilder<TestEntity>;
    store = TestBed.inject(TestEntityStore);

    formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, descriptors, testEntity, 'Test Entity');
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
    expect(formBuilder).toBeTruthy();
  });

  it('buildForm() renders a CUSTOM attribute with the component its descriptor names', () => {
    expect(fixture.debugElement.query(By.css('flex-box test-custom-control .test-custom-control'))).toBeTruthy();
    expect(component.form.get('custom')).toBeTruthy();
  });

  it('buildForm() instantiates from controls according to the descriptors.', () => {
    expect(fixture.debugElement.query(By.css('form > flex-box')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-textbox')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-textarea')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-checkbox')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-datepicker')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-radio')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box base-dropdown')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box lookup-control')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box app-related-entities-list')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box app-related-entities-list button[title="Add TestEntityComponent"]')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box app-components-list')).nativeElement).toBeTruthy();
    expect(fixture.debugElement.query(By.css('flex-box app-embedded-components-list')).nativeElement).toBeTruthy();
  });

  it('buildForm() adds created controls to the FormGroup', () => {
    expect(component.form.controls['id']).toBeTruthy();
    expect(component.form.controls['name']).toBeTruthy();
    expect(component.form.controls['description']).toBeTruthy();
    expect(component.form.controls['boolean']).toBeTruthy();
    expect(component.form.controls['date']).toBeTruthy();
    expect(component.form.controls['selectable']).toBeTruthy();
    expect(component.form.controls['enumValue']).toBeTruthy();
    expect(component.form.controls['lookupValue']).toBeTruthy();
    expect(component.form.controls['components']).toBeTruthy();
    expect(component.form.controls['ownedComponents']).toBeTruthy();
  });

  // The rows are edited on the child's own form now, not inline, so the attribute is an ordinary control
  // holding the array — the same shape COMPONENTS uses.
  it('buildForm() backs an EMBEDDED_COMPONENTS attribute with a plain FormControl', () => {
    expect(component.form.controls['embeddedComponents']).toBeInstanceOf(FormControl);
  });

  // The history and the stamped draft travel as one array value, which the control replaces whole.
  it('buildForm() renders a COMMENTS attribute backed by a plain FormControl holding the history', () => {
    const history = [{ author: 'Ada', createdAt: '2026-10-01T09:30:00.000Z', content: { type: 'doc' } }];
    const commentsAttr = new BaseEntityAttrDescriptor('comments', FormControlType.COMMENTS);
    const form: FormGroup = new FormGroup({});

    formBuilder.buildForm(component.formHost.viewContainerRef, form, store, [commentsAttr], testEntity, 'Test Entity', { comments: history });
    fixture.detectChanges();

    expect(form.controls['comments']).toBeInstanceOf(FormControl);
    expect(form.controls['comments'].value).toEqual(history);
    expect(fixture.debugElement.query(By.css('base-comments'))).toBeTruthy();
  });

  // A field the backend constrains beyond "not empty" — a slug, a locale tag — is rejected on the form the
  // user typed it into rather than by a 400 whose message comes from the server's validation locale.
  it('buildForm() applies the pattern declared on an attribute as a validator', () => {
    const slugAttr = new BaseEntityAttrDescriptor('slug', FormControlType.TEXT_BOX);
    slugAttr.pattern = '^[a-z0-9]+(-[a-z0-9]+)*$';
    const form: FormGroup = new FormGroup({});

    formBuilder.buildForm(component.formHost.viewContainerRef, form, store, [slugAttr], testEntity, 'Test Entity');

    const control = form.controls['slug'];
    control.setValue('Getting Started');
    expect(control.hasError('pattern')).toBe(true);
    control.setValue('getting-started');
    expect(control.valid).toBe(true);
  });

  // `Validators.pattern` passes on an empty value, so the two validators have to compose: a patterned field
  // that is also required must reject blank, and one that is not must accept it.
  it('buildForm() composes required with pattern rather than letting one imply the other', () => {
    const optional = new BaseEntityAttrDescriptor('optionalSlug', FormControlType.TEXT_BOX);
    optional.pattern = '^[a-z0-9]+(-[a-z0-9]+)*$';
    const mandatory = new BaseEntityAttrDescriptor('mandatorySlug', FormControlType.TEXT_BOX);
    mandatory.pattern = '^[a-z0-9]+(-[a-z0-9]+)*$';
    mandatory.required = true;
    const form: FormGroup = new FormGroup({});

    formBuilder.buildForm(component.formHost.viewContainerRef, form, store, [optional, mandatory], testEntity, 'Test Entity');

    form.controls['optionalSlug'].setValue('');
    expect(form.controls['optionalSlug'].valid).toBe(true);
    form.controls['mandatorySlug'].setValue('');
    expect(form.controls['mandatorySlug'].hasError('required')).toBe(true);
  });

  it('buildForm() creates a FormGroup for EMBEDDED_OBJECT and FormArray for EMBEDDED_LIST', () => {
    const embeddedObj = new BaseEntityAttrDescriptor('objectProp', FormControlType.EMBEDDED_OBJECT);
    const optionalList = new BaseEntityAttrDescriptor('optionalList', FormControlType.EMBEDDED_LIST);
    const requiredList = new BaseEntityAttrDescriptor('requiredList', FormControlType.EMBEDDED_LIST);
    requiredList.required = true;
    const form: FormGroup = new FormGroup({});

    formBuilder.buildForm(component.formHost.viewContainerRef, form, store, [embeddedObj, optionalList, requiredList], testEntity, 'Test Entity');

    expect(form.controls['objectProp']).toBeInstanceOf(FormGroup);
    expect(form.controls['optionalList']).toBeInstanceOf(FormArray);
    expect(form.controls['optionalList'].valid).toBe(true);
    expect(form.controls['requiredList']).toBeInstanceOf(FormArray);
    expect(form.controls['requiredList'].hasError('required')).toBe(true);
  });

  describe('tooltips', () => {
    function tooltipOf(attr: BaseEntityAttrDescriptor): MatTooltip | null {
      formBuilder.buildForm(component.formHost.viewContainerRef, new FormGroup({}), store, [attr], testEntity, 'Test Entity');
      fixture.detectChanges();
      return fixture.debugElement.query(By.css('base-textbox')).injector.get(MatTooltip, null);
    }

    it('shows the description of an attribute that has no translated tooltip', () => {
      const attr = new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX);
      attr.description = 'What the user sees';

      expect(tooltipOf(attr)?.message).toBe('What the user sees');
    });

    it('prefers the translation under the _tooltips node of the attribute scope', () => {
      TestBed.inject(TranslocoService).setTranslation({ test_entity: { _tooltips: { name: 'Translated hint' } } }, 'en', { merge: true });
      const attr = new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX);
      attr.setI18nContext('test_entity');
      attr.description = 'Untranslated hint';

      expect(tooltipOf(attr)?.message).toBe('Translated hint');
    });

    it('attaches no tooltip to an attribute with neither a key nor a description', () => {
      expect(tooltipOf(new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX))).toBeNull();
    });
  });

  it('buildForm() throws Error if a descriptor class is unknown.', () => {
    class DummySubclass extends AbstractAttrDescriptor {
      constructor() {
        super('', FormControlType.DROPDOWN);
      }
    }

    expect(() => formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, [new DummySubclass()], testEntity, 'Test Entity')).toThrow(
      new Error('Undefined subclass of AbstractAttrDescriptor'),
    );
  });

  it('buildForm() throws Error if a FormControlType is unknown.', () => {
    class DummySubclass extends AbstractAttrDescriptor {
      constructor() {
        super('', 'DummyType' as FormControlType);
      }
    }

    expect(() => formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, [new DummySubclass()], testEntity, 'Test Entity')).toThrow(new Error('Undefined form control type'));
  });
});

@Component({ selector: 'test-state-control', template: `<span class="test-state-control">state</span>` })
class TestStateControlComponent extends BaseFormControlComponent<TestEntity> {}

describe('BaseEntityFormBuilder, STATE attributes', () => {
  @Component({
    selector: 'mock-state-container',
    imports: [BaseFormHostDirective, FormsModule, ReactiveFormsModule],
    template: `
      <form [formGroup]="form">
        <ng-template baseFormHost></ng-template>
      </form>
    `,
  })
  class MockStateContainerComponent {
    form = new FormGroup({});
    @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) formHost!: BaseFormHostDirective;
  }

  const testEntity: Signal<TestEntity> = signal(new TestEntity());

  function setup(withStateControl: boolean) {
    TestBed.configureTestingModule({
      imports: [BaseFormHostDirective, MockStateContainerComponent],
      providers: [
        provideHttpClient(),
        { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
        provideRouter([]),
        provideTranslocoTesting({ translations: {} }),
        TestEntityStore,
        { provide: TestEntityService, useValue: setupMockService() },
        ...(withStateControl ? [{ provide: ENTITY_STATE_CONTROL, useValue: { component: TestStateControlComponent, stateAttributeOf: () => 'status' } }] : []),
      ],
    });
    const fixture = TestBed.createComponent(MockStateContainerComponent);
    const component = fixture.componentInstance;
    const formBuilder = TestBed.inject(BaseEntityFormBuilder) as unknown as BaseEntityFormBuilder<TestEntity>;
    const store = TestBed.inject(TestEntityStore);
    formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name'), new BaseEntityAttrDescriptor('status', FormControlType.STATE, 'Status')], testEntity, 'Test Entity');
    fixture.detectChanges();
    return { fixture, component };
  }

  it('renders a STATE attribute with the component ENTITY_STATE_CONTROL registers', () => {
    const { fixture } = setup(true);

    expect(fixture.debugElement.query(By.css('test-state-control .test-state-control'))).toBeTruthy();
    expect(fixture.debugElement.query(By.css('base-label'))).toBeNull();
  });

  it('falls back to a read-only label without an ENTITY_STATE_CONTROL', () => {
    const { fixture } = setup(false);

    expect(fixture.debugElement.query(By.css('base-label'))).toBeTruthy();
    expect(fixture.debugElement.query(By.css('test-state-control'))).toBeNull();
  });

  // Disabled controls are left out of `form.value`, which is what keeps the state out of the PUT — as long as some
  // control is enabled; a group whose every control is disabled reports them all.
  it('creates the FormControl of a STATE attribute disabled, so the form never saves it', () => {
    const { component } = setup(true);

    expect(component.form.get('status')?.disabled).toBe(true);
    expect(Object.keys(component.form.value)).toEqual(['name']);
  });
});

@Component({ selector: 'test-calculated-control', template: `<span class="test-calculated-control">calculated</span>` })
class TestCalculatedControlComponent extends BaseFormControlComponent<TestEntity> {}

describe('BaseEntityFormBuilder, CALCULATED attributes', () => {
  @Component({
    selector: 'mock-calculated-container',
    imports: [BaseFormHostDirective, FormsModule, ReactiveFormsModule],
    template: `
      <form [formGroup]="form">
        <ng-template baseFormHost></ng-template>
      </form>
    `,
  })
  class MockCalculatedContainerComponent {
    form = new FormGroup({});
    @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) formHost!: BaseFormHostDirective;
  }

  const testEntity: Signal<TestEntity> = signal(new TestEntity());

  function setup(withCalculatedControl: boolean) {
    TestBed.configureTestingModule({
      imports: [BaseFormHostDirective, MockCalculatedContainerComponent],
      providers: [
        provideHttpClient(),
        { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
        provideRouter([]),
        provideTranslocoTesting({ translations: {} }),
        TestEntityStore,
        { provide: TestEntityService, useValue: setupMockService() },
        ...(withCalculatedControl ? [{ provide: ENTITY_CALCULATED_CONTROL, useValue: { component: TestCalculatedControlComponent, calculatedAttributesOf: () => ['total'] } }] : []),
      ],
    });
    const fixture = TestBed.createComponent(MockCalculatedContainerComponent);
    const component = fixture.componentInstance;
    const formBuilder = TestBed.inject(BaseEntityFormBuilder) as unknown as BaseEntityFormBuilder<TestEntity>;
    const store = TestBed.inject(TestEntityStore);
    formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, [new BaseEntityAttrDescriptor('name', FormControlType.TEXT_BOX, 'Name'), new BaseEntityAttrDescriptor('total', FormControlType.CALCULATED, 'Total')], testEntity, 'Test Entity');
    fixture.detectChanges();
    return { fixture, component };
  }

  it('renders a CALCULATED attribute with the component ENTITY_CALCULATED_CONTROL registers', () => {
    const { fixture } = setup(true);

    expect(fixture.debugElement.query(By.css('test-calculated-control .test-calculated-control'))).toBeTruthy();
  });

  it('falls back to a read-only label without an ENTITY_CALCULATED_CONTROL', () => {
    const { fixture } = setup(false);

    expect(fixture.debugElement.query(By.css('base-label'))).toBeTruthy();
    expect(fixture.debugElement.query(By.css('test-calculated-control'))).toBeNull();
  });

  it('creates the FormControl of a CALCULATED attribute disabled, so the form never saves it', () => {
    const { component } = setup(true);

    expect(component.form.get('total')?.disabled).toBe(true);
    expect(Object.keys(component.form.value)).toEqual(['name']);
  });
});

@Component({ selector: 'test-document-reference-control', template: `<span class="test-document-reference-control">document</span>` })
class TestDocumentReferenceControl extends BaseFormControlComponent<TestEntity> {}

describe('BaseEntityFormBuilder, entity reference controls', () => {
  @Component({
    selector: 'mock-document-reference-container',
    imports: [BaseFormHostDirective, FormsModule, ReactiveFormsModule],
    template: `
      <form [formGroup]="form">
        <ng-template baseFormHost></ng-template>
      </form>
    `,
  })
  class MockDocumentReferenceContainerComponent {
    form = new FormGroup({});
    @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) formHost!: BaseFormHostDirective;
  }

  it('uses the registered control for a foreign key linked to its entity type', () => {
    TestBed.configureTestingModule({
      imports: [BaseFormHostDirective, MockDocumentReferenceContainerComponent],
      providers: [
        BaseEntityFormBuilder,
        provideHttpClient(),
        { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
        provideRouter([]),
        provideTranslocoTesting({ translations: {} }),
        TestEntityStore,
        { provide: TestEntityService, useValue: setupMockService() },
        { provide: ENTITY_REFERENCE_CONTROLS, multi: true, useValue: { linkedEntityType: 'Document', component: TestDocumentReferenceControl } },
      ],
    });

    const fixture = TestBed.createComponent(MockDocumentReferenceContainerComponent);
    const component = fixture.componentInstance;
    const store = TestBed.inject(TestEntityStore);
    const formBuilder = TestBed.inject(BaseEntityFormBuilder) as unknown as BaseEntityFormBuilder<TestEntity>;
    const noticeOfRace = new BaseEntityAttrDescriptor('noticeOfRace', FormControlType.FOREIGN_KEY, 'Notice of race');
    noticeOfRace.linkedEntityType = 'Document';
    formBuilder.buildForm(component.formHost.viewContainerRef, component.form, store, [noticeOfRace], signal(new TestEntity()), 'Test Entity');
    fixture.detectChanges();

    expect(fixture.debugElement.query(By.css('test-document-reference-control .test-document-reference-control'))).toBeTruthy();
    expect(fixture.debugElement.query(By.css('base-foreign-key'))).toBeNull();
  });
});
