import { BaseEntityLoadResponse } from './lib/base-entity-service/base-entity-load-response';
import { BreakpointObserver } from '@angular/cdk/layout';
import { RouterTestingHarness } from '@angular/router/testing';
import { BaseEntityListComponent } from './lib/base-list/base-entity-list.component';
import { BaseUrlSegments } from './lib/base-form-navigator/base-url-segments';
import { BaseEntityStatusbarComponent } from './lib/base-statusbar/base-entity-statusbar.component';
import { BaseEntityToolbarComponent } from './lib/base-toolbar/base-entity-toolbar.component';
import { BaseEntityContainerComponent } from './lib/base-entity-container.component';
import { BaseEntityFormComponent } from './lib/base-form/base-entity-form.component';
import { BaseFormControlComponent } from './lib/base-form/base-form-control.component';
import { BaseEntityFormBuilder } from './lib/base-form/base-entity-form.builder';
import { ANIMATION_MODULE_TYPE, Component, ComponentRef, EnvironmentProviders, inject, input, InputSignal, OnInit, Provider, Signal, signal, Type, ViewChild } from '@angular/core';
import { FormBuilder, FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { BaseFormHostDirective } from './lib/base-form/base-form-host.directive';
import { TestEntity, TestEnum } from './lib/test-entity';
import { AbstractAttrDescriptor, FormControlType } from './lib/base-entity/abstact-attr.descriptor';
import { BaseEntityAttrDescriptor } from './lib/base-entity/base-entity-attr.descriptor';
import { TestBed } from '@angular/core/testing';
import { BaseEntityDescriptor, BaseEntityDescriptorOptions, EntityTabDescriptor } from './lib/base-entity/base-entity.descriptor';
import { TestEntityStore } from './lib/test-entity.store';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, ROUTER_OUTLET_DATA, RouterOutlet, Routes } from '@angular/router';
import { ENTITY_NAME_ROUTE_DATA_KEY } from './lib/base-form-navigator/entity-route.registry';
import { TestEntityService } from './lib/base-entity-service/test-entity.service';
import { CONFIGURATION_OPTIONS, ConfigurationService, LayoutService, NGXLogger, NgxLoggerLevel, provideLogger, RUNTIME_CONFIGURATION } from '@processpuzzle/util';
import { TestConfiguration } from './lib/test-configuration';
import { BaseEntityTabsComponent } from './lib/base-tabs/base-entity-tabs.component';
import { of, throwError } from 'rxjs';
import { MockBreakpointObserver, provideTranslocoTesting, type TranslationsMap } from '@processpuzzle/test-util';
import { FlexboxDescriptor } from './lib/base-entity/flexboxDescriptor';
import { Mocked, vi } from 'vitest';
import { mock } from 'vitest-mock-extended';
import type { NavigationPayload } from './lib/base-form-navigator/navigation-payload';
import { BaseFormNavigatorSingletonStore } from './lib/base-form-navigator/base-form-navigator.store';

const LOGGING_CONFIGURATION = {
  level: NgxLoggerLevel.OFF,
  serverLogLevel: NgxLoggerLevel.OFF,
  disableConsoleLogging: true,
};

function provideTestLogger(): Provider {
  return {
    provide: NGXLogger,
    useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() },
  };
}

@Component({
  selector: 'mock-control-container',
  template: `
    <form [formGroup]="baseEntityForm" (ngSubmit)="onSubmit()">
      <ng-template baseFormHost></ng-template>
    </form>
  `,
  standalone: true,
  imports: [BaseFormHostDirective, ReactiveFormsModule],
})
export class MockControlContainerComponent<C extends BaseFormControlComponent<TestEntity>> implements OnInit {
  @ViewChild(BaseFormHostDirective, { static: true, read: BaseFormHostDirective }) componentHost!: BaseFormHostDirective;
  componentRef?: ComponentRef<C>;
  componentType: Signal<Type<C>> = input.required();
  config: Signal<BaseEntityAttrDescriptor> = input.required();
  entity: Signal<TestEntity> = input.required<TestEntity>();
  protected baseEntityForm!: FormGroup;
  protected formBuilder = inject(FormBuilder);
  protected entityFormBuilder = inject(BaseEntityFormBuilder);

  // region Angular lifacycle hooks
  ngOnInit(): void {
    this.baseEntityForm = this.formBuilder.group({});
    this.createFromControl();
  }

  // endregion

  // region event handler methods
  onSubmit() {
    console.log(this.baseEntityForm.value);
  }

  // endregion

  // region, protected, private helper methods
  private createFromControl() {
    const currentAttrValue = Reflect.get(this.entity(), this.config().attrName);
    this.componentHost.viewContainerRef.clear();
    this.componentRef = this.componentHost.viewContainerRef.createComponent<C>(this.componentType());
    this.componentRef.instance.formGroup = this.baseEntityForm;
    this.componentRef.instance.config = this.config as unknown as InputSignal<BaseEntityAttrDescriptor>;
    this.componentRef.instance.entity = this.entity as unknown as InputSignal<TestEntity>;
    this.componentRef.instance.entityName = signal('TestEntity') as unknown as InputSignal<string>;
    this.componentRef.instance.value = signal(currentAttrValue) as unknown as InputSignal<unknown>;
    // Mirrors what BaseEntityFormBuilder hands to every control it creates.
    this.componentRef.instance.formBuilder = this.entityFormBuilder as unknown as BaseEntityFormBuilder<TestEntity>;
    this.baseEntityForm.addControl(this.config().attrName, this.createControl(currentAttrValue));
  }

  /** Mirrors `BaseEntityFormBuilder`: every attribute, embedded children included, is a plain control. */
  private createControl(currentAttrValue: unknown) {
    const validators = [];
    if (this.config().required) validators.push(Validators.required);
    if (this.config().pattern) validators.push(Validators.pattern(this.config().pattern as string));

    return new FormControl({ value: currentAttrValue, disabled: this.config().disabled }, validators);
  }

  // endregion
}

@Component({
  selector: 'dummy-component',
  template: ` <div></div>`,
  standalone: true,
})
export class DummyComponent {}

/** Stands in for a route that hosts nested screens, as an entity's details route hosts an embedded child's. */
@Component({
  selector: 'dummy-outlet-component',
  template: ` <router-outlet /> `,
  standalone: true,
  imports: [RouterOutlet],
})
export class DummyOutletComponent {}

/**
 * The shape the framework's own routes have: the entity is named on the branch (`ENTITY_NAME_ROUTE_DATA_KEY`)
 * and the row on its `:entityId/details` child, and an embedded child hangs below that details route. Both are
 * what `readEmbeddedBreadcrumb` reads, so a spec that navigates these routes gets a real breadcrumb.
 */
/** URL segment of the extra tab the test entity offers. */
export const TEST_ENTITY_TAB_SEGMENT = 'preview';

/** An entity whose screens are hosted *inside* `TestEntity`'s extra tab — see TEST_ENTITY_ROUTES. */
export const HOSTED_ENTITY_NAME = 'Hosted Entity';
export const HOSTED_SCREENS_SEGMENT = 'hosted-screens';

export const TEST_ENTITY_ROUTES: Routes = [
  {
    path: 'test-entity',
    data: { [ENTITY_NAME_ROUTE_DATA_KEY]: 'TestEntity' },
    children: [
      { path: BaseUrlSegments.ListForm, component: DummyComponent },
      // Stands in for an entity's extra tab (see EntityTabDescriptor) — a sibling of the details route,
      // sharing its `<entity>/<id>` prefix, which is the shape the navigator counts back over.
      //
      // A *container* tab, like base-app's Preview: it hosts another entity's screens below it, which is the
      // one arrangement where the innermost screen in the URL is not this entity's. The nested shape mirrors
      // what `entityScreenRoute` emits — a host segment, then the hosted entity's own snake-case segment.
      {
        path: ':' + BaseUrlSegments.EntityID + '/' + TEST_ENTITY_TAB_SEGMENT,
        component: DummyOutletComponent,
        children: [
          {
            path: HOSTED_SCREENS_SEGMENT,
            children: [{ path: 'hosted-entity', data: { [ENTITY_NAME_ROUTE_DATA_KEY]: HOSTED_ENTITY_NAME }, children: [{ path: BaseUrlSegments.ListForm, component: DummyComponent }] }],
          },
        ],
      },
      {
        path: ':' + BaseUrlSegments.EntityID + '/' + BaseUrlSegments.DetailsForm,
        component: DummyOutletComponent,
        children: [
          {
            path: 'embedded-component',
            data: { [ENTITY_NAME_ROUTE_DATA_KEY]: 'Embedded Component' },
            children: [
              { path: ':' + BaseUrlSegments.EntityID + '/' + BaseUrlSegments.DetailsForm, component: DummyComponent },
              // The embedded child's own extra tab, beside its details form.
              { path: ':' + BaseUrlSegments.EntityID + '/' + TEST_ENTITY_TAB_SEGMENT, component: DummyComponent },
            ],
          },
        ],
      },
    ],
  },
];

function createEntityDescriptor(attrDescriptors: AbstractAttrDescriptor[], options: Partial<BaseEntityDescriptorOptions> = {}) {
  const entityDescriptor = new BaseEntityDescriptor({
    store: TestEntityStore,
    attrDescriptors: attrDescriptors,
    entityName: 'TestEntity',
    entityTitle: 'Test Entity',
    ...options,
  });
  return entityDescriptor;
}

export const testEntity_1 = new TestEntity('1', 'hello', 'anything', false, 100, new Date('2024-01-18T20:02:27.000Z'), TestEnum.VALUE_ONE);
export const testEntity_2 = new TestEntity('2', 'bella', 'something', true, 200, new Date('2023-02-18T20:02:27.000Z'), TestEnum.VALUE_TWO);
export const newTestEntity = new TestEntity('3', 'new', 'new description', true, 300, new Date('2024-02-18T20:02:27.000Z'), TestEnum.VALUE_THREE);
export const MOCK_API_RESPONSE: TestEntity[] = [testEntity_1, testEntity_2];
export const MOCK_PAGED_RESPONSE: BaseEntityLoadResponse<TestEntity> = { number: 33, size: 2, totalElements: 666, totalPages: 333, content: MOCK_API_RESPONSE };

export function setupMockService({
  isApiFailed = false,
  payload = MOCK_API_RESPONSE,
}: {
  isApiFailed?: boolean;
  payload?: TestEntity[] | BaseEntityLoadResponse<TestEntity>;
} = {}): Mocked<TestEntityService> {
  const mockService = mock<TestEntityService>();
  if (isApiFailed) {
    mockService.add.mockReturnValue(throwError(() => ({ message: 'API Failed' })));
    mockService.delete.mockReturnValue(throwError(() => ({ message: 'API Failed' })));
    mockService.deleteAll.mockReturnValue(throwError(() => ({ message: 'API Failed' })));
    mockService.findByQuery.mockReturnValue(throwError(() => ({ message: 'API Failed' })));
    mockService.update.mockReturnValue(throwError(() => ({ message: 'API Failed' })));
  } else {
    mockService.add.mockReturnValue(of(newTestEntity));
    mockService.delete.mockReturnValue(of(undefined));
    mockService.deleteAll.mockReturnValue(of(undefined));
    if (payload) mockService.findByQuery.mockReturnValue(of(payload));
    else mockService.findByQuery.mockReturnValue(of(MOCK_API_RESPONSE));
    Reflect.set(testEntity_1, 'name', 'changed');
    mockService.update.mockReturnValue(of(testEntity_1));
  }
  return mockService;
}

export async function setupListComponentTest(
  attrDescriptors: BaseEntityAttrDescriptor[],
  entities: TestEntity[],
  requestPayload?: NavigationPayload,
  customizeDescriptor?: (descriptor: BaseEntityDescriptor) => void,
  options: Partial<BaseEntityDescriptorOptions> = {},
) {
  const entityDescriptor = createEntityDescriptor(attrDescriptors, options);
  customizeDescriptor?.(entityDescriptor);
  const runtimeConfigMock = {
    BASE_CONFIGURATION: { THIRD_PARTY_ROOT: 'http://localhost:4200/services/generic-message/api/v1' },
    LOGGING_CONFIGURATION,
  };
  const mockService = mock<TestEntityService>();
  mockService.findByQuery.mockReturnValue(of(entities));

  await TestBed.configureTestingModule({
    imports: [BaseEntityListComponent],
    providers: [
      { provide: ANIMATION_MODULE_TYPE, useValue: 'NoopAnimations' },
      provideLogger(LOGGING_CONFIGURATION),
      provideTestLogger(),
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([
        { path: 'home', component: DummyComponent },
        { path: 'test-entity/:id/details', component: DummyComponent },
        { path: 'test-entity/list', component: DummyComponent },
        { path: 'test-entity-component/:id/details', component: DummyComponent },
        { path: 'test-entity-component/list', component: DummyComponent },
      ]),
      { provide: TestEntityService, useValue: mockService },
      { provide: 'BASE_ENTITY_SERVICE', useValue: TestEntityService },
      { provide: CONFIGURATION_OPTIONS, useValue: { urlFactory: () => ['environments/config.common.json'], log: true } },
      provideTranslocoTesting({ translations: {} }),
      {
        provide: ROUTER_OUTLET_DATA,
        useFactory: () => {
          entityDescriptor.store = inject(TestEntityStore);
          return signal(entityDescriptor);
        },
        deps: [TestEntityStore],
      },
      { provide: RUNTIME_CONFIGURATION, useValue: runtimeConfigMock },
      { provide: TestConfiguration, useValue: runtimeConfigMock },
    ],
  }).compileComponents();

  await RouterTestingHarness.create('test-entity/list');
  const store = TestBed.inject(TestEntityStore);
  const formNavigator = TestBed.inject(BaseFormNavigatorSingletonStore);
  entityDescriptor.store = store;
  if (requestPayload) await formNavigator.navigateToList('TestEntity', 'home', requestPayload);
  const fixture = TestBed.createComponent(BaseEntityListComponent<TestEntity>);
  const component = fixture.componentInstance;
  vi.spyOn(store, 'load');
  fixture.detectChanges();
  TestBed.flushEffects();

  return { fixture, component, store, formNavigator };
}

export async function setupFormComponentTest(
  attrDescriptors: AbstractAttrDescriptor[],
  entity = new TestEntity(),
  isEntityNew = false,
  extraProviders: Provider[] = [],
  options: Partial<BaseEntityDescriptorOptions> = {},
) {
  const entityDescriptor = createEntityDescriptor(attrDescriptors, options);
  const runtimeConfigMock = {
    BASE_CONFIGURATION: { THIRD_PARTY_ROOT: 'http://localhost:4200/services/generic-message/api/v1' },
    LOGGING_CONFIGURATION,
  };
  const mockService = setupMockService();

  await TestBed.configureTestingModule({
    imports: [BaseEntityFormComponent, BaseFormHostDirective],
    providers: [
      provideLogger(LOGGING_CONFIGURATION),
      provideTestLogger(),
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      ConfigurationService,
      { provide: TestEntityStore, useClass: TestEntityStore, deps: [TestEntityService] },
      { provide: TestEntityService, useValue: mockService },
      { provide: ROUTER_OUTLET_DATA, useValue: signal(entityDescriptor) },
      { provide: 'BASE_ENTITY_SERVICE', useValue: TestEntityService },
      { provide: CONFIGURATION_OPTIONS, useValue: { urlFactory: () => ['environments/config.common.json'], log: true } },
      { provide: RUNTIME_CONFIGURATION, useValue: runtimeConfigMock },
      { provide: TestConfiguration, useValue: runtimeConfigMock },
      provideTranslocoTesting({ translations: {} }),
      ...extraProviders,
    ],
  }).compileComponents();

  const fixture = TestBed.createComponent(BaseEntityFormComponent<TestEntity>);
  const component = fixture.componentInstance as BaseEntityFormComponent<TestEntity>;
  const store = TestBed.inject(TestEntityStore);
  const formNavigator = TestBed.inject(BaseFormNavigatorSingletonStore);
  entityDescriptor.store = store;
  const testEntity = isEntityNew ? new TestEntity() : entity;
  const id = isEntityNew ? BaseUrlSegments.NewEntity : testEntity.id;
  component.entity = signal<TestEntity>(testEntity);
  component.entityId = signal<string>(id) as unknown as InputSignal<string>;
  component.entityDescriptor = signal<BaseEntityDescriptor>(entityDescriptor);
  fixture.detectChanges();
  TestBed.flushEffects();

  return { fixture, component, store, formNavigator };
}

export async function setupFormControlTest<C extends BaseFormControlComponent<TestEntity>>(
  controlType: Type<C>,
  config: FlexboxDescriptor | BaseEntityAttrDescriptor,
  entity: TestEntity,
  providers: (Provider | EnvironmentProviders)[] = [],
) {
  await TestBed.configureTestingModule({
    imports: [MockControlContainerComponent],
    providers: [provideLogger(LOGGING_CONFIGURATION), provideTestLogger(), provideRouter([]), provideTranslocoTesting({ translations: {} }), ...providers],
  }).compileComponents();

  const fixture = TestBed.createComponent(MockControlContainerComponent<C>);
  const containerComponent = fixture.componentInstance;
  containerComponent.componentType = signal(controlType);
  containerComponent.config = signal<BaseEntityAttrDescriptor>(config as BaseEntityAttrDescriptor);
  containerComponent.entity = signal<TestEntity>(entity);
  fixture.detectChanges();
  const component = containerComponent.componentRef?.instance;

  return { fixture, containerComponent, component };
}

/**
 * `translations` are registered before the first render on purpose: `TranslocoPipe` memoises per
 * key + params, so translations installed after `detectChanges()` are not picked up.
 */
export async function setupContainerComponentTest(
  componentType: Type<BaseEntityContainerComponent | BaseEntityTabsComponent | BaseEntityToolbarComponent<TestEntity> | BaseEntityStatusbarComponent>,
  translations: TranslationsMap = {},
  extraProviders: Provider[] = [],
  extraTabs: EntityTabDescriptor[] = [],
  options: Partial<BaseEntityDescriptorOptions> = {},
) {
  const checkboxConfig = new BaseEntityAttrDescriptor('boolean', FormControlType.CHECKBOX);
  const labelConfig = new BaseEntityAttrDescriptor('description', FormControlType.LABEL);
  const entityDescriptor = new BaseEntityDescriptor({
    ...options,
    store: TestEntityStore,
    attrDescriptors: [checkboxConfig, labelConfig],
    entityName: 'TestEntity',
    entityTitle: 'Test Entity',
    // Declared before the first change detection below, because BaseEntityTabsComponent registers the
    // segments in ngOnInit — a tab added afterwards would render but never be recognized in a URL.
    extraTabs,
  });
  const runtimeConfigMock = { TEST_SERVICE_ROOT: 'http://localhost:4200/services/generic-message/api/v1', LOGGING_CONFIGURATION };

  const mockService = setupMockService();

  await TestBed.configureTestingModule({
    imports: [componentType],
    providers: [
      { provide: ANIMATION_MODULE_TYPE, useValue: 'NoopAnimations' },
      provideHttpClient(),
      provideHttpClientTesting(),
      provideLogger(LOGGING_CONFIGURATION),
      provideTestLogger(),
      provideRouter(TEST_ENTITY_ROUTES),
      provideTranslocoTesting({ translations }),
      LayoutService,
      { provide: TestEntityStore, useClass: TestEntityStore, deps: [TestEntityService] },
      { provide: BreakpointObserver, useClass: MockBreakpointObserver },
      { provide: TestEntityService, useValue: mockService },
      { provide: RUNTIME_CONFIGURATION, useValue: runtimeConfigMock },
      ...extraProviders,
    ],
  }).compileComponents();

  const router = await RouterTestingHarness.create('test-entity/list');
  const fixture = TestBed.createComponent(componentType);
  const store = TestBed.inject(TestEntityStore);
  const formNavigator = TestBed.inject(BaseFormNavigatorSingletonStore);
  const breakpointObserver = TestBed.inject(BreakpointObserver) as unknown as MockBreakpointObserver;
  const component = fixture.componentInstance;
  entityDescriptor.store = store;
  store.load({});
  component.entityDescriptor = signal<BaseEntityDescriptor>(entityDescriptor) as unknown as InputSignal<BaseEntityDescriptor>;
  breakpointObserver.resize(1280);
  fixture.detectChanges();

  return { fixture, component, store, router, breakpointObserver, formNavigator };
}
