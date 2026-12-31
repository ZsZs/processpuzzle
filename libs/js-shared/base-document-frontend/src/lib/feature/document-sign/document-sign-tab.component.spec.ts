import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { provideTranslocoTesting } from '@processpuzzle/test-util';
import { NGXLogger, RUNTIME_CONFIGURATION, SessionUser } from '@processpuzzle/util';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { DocumentDataContext } from '../report/document-data-context';
import { DocumentReaderComponent } from './document-reader.component';
import { DocumentSignTabComponent } from './document-sign-tab.component';

const SERVICE_ROOT = 'http://localhost:3000/organizations/processpuzzle-testbed';
const SIGNATURES = `${SERVICE_ROOT}/documents/contract/signatures`;

const signature = (id: string, signedBy = 'Ada') => ({
  id,
  documentId: 'contract',
  locale: 'en',
  revision: 2,
  contentHash: 'h',
  subjectType: 'employee',
  subjectId: 'e-1',
  signedBy,
  signedAt: '2026-10-17T10:00:00Z',
});

describe('DocumentSignTabComponent', () => {
  let fixture: ComponentFixture<DocumentSignTabComponent>;
  let controller: HttpTestingController;

  const providers = () => [
    provideHttpClient(),
    provideHttpClientTesting(),
    provideTranslocoTesting({ translations: { en: { 'base_document.document.sign.button': 'Sign' } } }),
    { provide: NGXLogger, useValue: { trace: vi.fn(), debug: vi.fn(), info: vi.fn(), warn: vi.fn(), error: vi.fn(), fatal: vi.fn() } },
    { provide: RUNTIME_CONFIGURATION, useValue: { BASE_CONFIGURATION: { BACKEND_SERVICE_ROOT: SERVICE_ROOT } } },
  ];

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: providers(),
    });
    fixture = TestBed.createComponent(DocumentSignTabComponent);
    controller = TestBed.inject(HttpTestingController);
  });

  async function render(subject?: { subjectType: string; subjectId: string }) {
    fixture.componentRef.setInput('entityId', 'contract');
    if (subject) {
      fixture.componentRef.setInput('subjectType', subject.subjectType);
      fixture.componentRef.setInput('subjectId', subject.subjectId);
    }
    fixture.detectChanges();
    await fixture.whenStable();
  }

  async function settle() {
    for (let turn = 0; turn < 3; turn++) await new Promise<void>((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
  }

  function expectPublished(locale = 'en') {
    return controller.expectOne((candidate) => candidate.url === `${SERVICE_ROOT}/documents/contract/translations/${locale}`);
  }

  function expectSignatures() {
    return controller.expectOne((candidate) => candidate.url === SIGNATURES && candidate.method === 'GET');
  }

  function byTestId(id: string): HTMLElement | null {
    return fixture.nativeElement.querySelector(`[data-testid="${id}"]`);
  }

  /** With a subject, the tab reads the document for its input ports before it lists the signatures. */
  async function answerDocument(inputPorts: unknown[] = []) {
    controller.match((candidate) => candidate.url === `${SERVICE_ROOT}/documents/contract`).forEach((request) => request.flush({ id: 'contract', title: 'Contract', sourceLocale: 'en', inputPorts }));
    await settle();
  }

  async function publishedWith(signatures: unknown[], subject?: { subjectType: string; subjectId: string }) {
    await render(subject);
    const content = expectPublished();
    expect(content.request.params.get('draft')).toBe('false');
    content.flush({ locale: 'en', status: 'PUBLISHED', blocks: [{ id: 'intro', kind: 'TEXT', content: { type: 'doc', content: [] } }] });
    await settle();
    await answerDocument();
    expectSignatures().flush(signatures);
    await settle();
  }

  /** What is signed is what readers are served, so the tab reads the published snapshot, never the draft. */
  it('shows the published content read-only', async () => {
    await publishedWith([]);

    const reader = fixture.debugElement.query(By.directive(DocumentReaderComponent))?.componentInstance as DocumentReaderComponent;
    expect(reader.blocks()).toHaveLength(1);
    expect(byTestId('document-sign-none')).not.toBeNull();
  });

  /** A signature for nobody in particular proves nothing, so without a subject there is nothing to press. */
  it('offers no sign button without a subject in the link', async () => {
    await publishedWith([signature('s-1')]);

    expect(byTestId('document-sign-button')).toBeNull();
    expect(byTestId('document-signature-s-1')).not.toBeNull();
  });

  it('narrows the list to the subject and signs only after the reader accepts', async () => {
    await render({ subjectType: 'employee', subjectId: 'e-1' });
    expectPublished().flush({ locale: 'en', status: 'PUBLISHED', blocks: [] });
    await settle();
    await answerDocument();
    const list = expectSignatures();
    expect(list.request.params.get('subjectId')).toBe('e-1');
    list.flush([]);
    await settle();

    const button = byTestId('document-sign-button') as HTMLButtonElement;
    expect(button.disabled).toBe(true);

    (byTestId('document-sign-accept')?.querySelector('input') as HTMLInputElement).click();
    fixture.detectChanges();
    expect(button.disabled).toBe(false);

    button.click();
    const post = controller.expectOne((candidate) => candidate.url === SIGNATURES && candidate.method === 'POST');
    expect(post.request.body).toEqual({ subjectType: 'employee', subjectId: 'e-1', locale: 'en' });
    post.flush(signature('s-9', 'Grace'));
    await settle();

    expect(byTestId('document-signed')?.textContent).toContain('base_document.document.sign.signed');
    expect(byTestId('document-sign-button')).toBeNull();
    expect(byTestId('document-signature-s-9')).not.toBeNull();
  });

  /** The signature the user gave before the page was loaded again is theirs, recognised by the signer's id. */
  describe('a signature already in the list', () => {
    const subject = { subjectType: 'employee', subjectId: 'e-1' };

    it('is shown as signed, with no button, when it is the signed-in user own signature', async () => {
      TestBed.inject(SessionUser).set({ userId: 'kc-ada' });

      await publishedWith([{ ...signature('s-1'), signedById: 'kc-ada' }], subject);

      expect(byTestId('document-signed')).not.toBeNull();
      expect(byTestId('document-sign-button')).toBeNull();
      expect(byTestId('document-signature-s-1')).not.toBeNull();
    });

    it('does not stop somebody else signing, even a person of the same name', async () => {
      TestBed.inject(SessionUser).set({ userId: 'kc-other-ada' });

      await publishedWith([{ ...signature('s-1'), signedById: 'kc-ada' }], subject);

      expect(byTestId('document-signed')).toBeNull();
      expect(byTestId('document-sign-button')).not.toBeNull();
    });

    it('belongs to nobody in particular when the server kept no id for it', async () => {
      TestBed.inject(SessionUser).set({ userId: 'kc-ada' });

      await publishedWith([signature('s-1')], subject);

      expect(byTestId('document-signed')).toBeNull();
      expect(byTestId('document-sign-button')).not.toBeNull();
    });

    it('leaves the button when nobody is signed in', async () => {
      await publishedWith([{ ...signature('s-1'), signedById: 'kc-ada' }], subject);

      expect(byTestId('document-sign-button')).not.toBeNull();
    });
  });

  it('shows a refused signature beside the button', async () => {
    await publishedWith([], { subjectType: 'employee', subjectId: 'e-1' });
    (byTestId('document-sign-accept')?.querySelector('input') as HTMLInputElement).click();
    fixture.detectChanges();

    (byTestId('document-sign-button') as HTMLButtonElement).click();
    controller
      .expectOne((candidate) => candidate.url === SIGNATURES && candidate.method === 'POST')
      .flush({ errorId: 'document.sign.not-published', errorText: 'Nothing to sign' }, { status: 409, statusText: 'Conflict' });
    await settle();

    expect(fixture.nativeElement.querySelector('[role="alert"]')?.textContent).toContain('Nothing to sign');
    expect(byTestId('document-sign-button')).not.toBeNull();
  });

  it('fills the data fields from the subject and signs with the values shown', async () => {
    const context = {
      loading: signal(false),
      error: signal(undefined),
      isComplete: signal(true),
      bind: vi.fn(),
      resolve: () => 'Maria Lopez',
      describeObject: vi.fn(async () => 'Employee: Maria Lopez'),
    };
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [...providers(), { provide: EntityDefinitionRegistry, useValue: { byName: async () => ({ code: 'employee', name: 'Employee' }) } }],
    }).overrideComponent(DocumentSignTabComponent, { set: { providers: [{ provide: DocumentDataContext, useValue: context }] } });
    fixture = TestBed.createComponent(DocumentSignTabComponent);
    controller = TestBed.inject(HttpTestingController);
    const ports = [{ name: 'employee', type: 'ENTITY_REF', entityType: 'Employee' }];
    const field = { type: 'doc', content: [{ type: 'paragraph', content: [{ type: 'dataField', attrs: { path: 'employee.name', format: 'text' } }] }] };

    await render({ subjectType: 'employee', subjectId: 'e-1' });
    expectPublished().flush({ locale: 'en', status: 'PUBLISHED', blocks: [{ id: 'intro', kind: 'TEXT', content: field }] });
    await settle();
    await answerDocument(ports);
    expectSignatures().flush([signature('s-0', 'Grace')]);
    await settle();
    expect(byTestId('document-signature-s-0')?.textContent).toContain('Employee: Maria Lopez');
    expect(byTestId('document-signature-s-0')?.textContent).not.toContain('e-1');
    (byTestId('document-sign-accept')?.querySelector('input') as HTMLInputElement).click();
    fixture.detectChanges();
    (byTestId('document-sign-button') as HTMLButtonElement).click();

    expect(context.bind).toHaveBeenCalledWith(expect.anything(), { employee: 'e-1' });
    const post = controller.expectOne((candidate) => candidate.url === SIGNATURES && candidate.method === 'POST');
    expect(post.request.body.fieldValues).toEqual({ 'employee.name': 'Maria Lopez' });
  });

  it('says so when nothing is published', async () => {
    await render({ subjectType: 'employee', subjectId: 'e-1' });
    expectPublished().flush({ message: 'none' }, { status: 404, statusText: 'Not Found' });
    await settle();

    expect(byTestId('document-sign-not-published')).not.toBeNull();
    controller.expectNone((candidate) => candidate.url === SIGNATURES);
  });

  it('reports any other failure', async () => {
    await render();
    expectPublished().flush({ message: 'boom' }, { status: 500, statusText: 'Server Error' });
    await settle();

    expect(fixture.nativeElement.querySelector('[role="alert"]')).not.toBeNull();
  });
});
