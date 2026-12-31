import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, Injector, input, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatIcon } from '@angular/material/icon';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { EntityDefinitionRegistry } from '@processpuzzle/base-entity';
import { SessionUser } from '@processpuzzle/util';
import { formatValue } from '@processpuzzle/widgets';
import { firstValueFrom } from 'rxjs';
import { Document, DocumentBlock, DocumentSignature, DocumentSignatureSubject, PortType } from '../../domain/base-document';
import { BaseDocumentService } from '../../domain/base-document.service';
import { BaseDocumentStore } from '../../domain/base-document.store';
import { DATA_FIELD_NODE } from '../document-editor/data-field-node';
import { DocumentDataContext } from '../report/document-data-context';
import { DocumentReaderComponent } from './document-reader.component';

/**
 * The Sign tab, mounted at `document/<id>/sign`: the document's *published* content, read-only, and — when
 * the link says whom the signature is for — an "I accept" box and a Sign button.
 *
 * **Whom it is signed for comes from the link** — `?subjectType=employee&subjectId=<id>` — because one
 * document serves many objects and nothing on this screen could know which one is meant. The task dashboard
 * builds that link from the run's subject; opened without it, the tab is a reader with the signature list and
 * no button, since a signature for nobody in particular proves nothing.
 *
 * **The tick box is the act of acceptance.** A signature records that its signer accepted what they read, so
 * the button is enabled only once they have said so, and it signs the revision that was shown — the server
 * signs the current publication, which is the one this tab just loaded.
 *
 * Who signs is not chosen here at all: the server takes it from the token.
 */
@Component({
  selector: 'pp-document-sign-tab',
  standalone: true,
  imports: [DatePipe, DocumentReaderComponent, MatButton, MatCheckbox, MatIcon, TranslocoPipe],
  // What the reader's data fields resolve against: the object the document is signed for.
  providers: [DocumentDataContext],
  template: `
    <div class="pp-document-sign">
      @if (isLoading()) {
        <p>{{ 'base_document.document.sign.loading' | transloco }}</p>
      } @else if (notPublished()) {
        <p data-testid="document-sign-not-published">{{ 'base_document.document.sign.not_published' | transloco }}</p>
      } @else if (loadError(); as error) {
        <p role="alert">{{ error }}</p>
      } @else {
        <h2 class="pp-document-sign__title">{{ title() }}</h2>
        <pp-document-reader [documentId]="entityId()" [locale]="locale()" [blocks]="blocks()" />

        <section class="pp-document-sign__panel" data-testid="document-sign-panel">
          @if (subject()) {
            @if (ownSignature(); as signature) {
              <p class="pp-document-sign__done" data-testid="document-signed">
                <mat-icon>verified</mat-icon>
                {{ 'base_document.document.sign.signed' | transloco: { signer: signature.signedBy, date: (signature.signedAt | date: 'medium') } }}
              </p>
              @if (changedSinceSigned().length > 0) {
                <div data-testid="document-sign-changed">
                  <p>{{ 'base_document.document.sign.changed' | transloco }}</p>
                  <ul class="pp-document-sign__list">
                    @for (field of changedSinceSigned(); track field.path) {
                      <li>{{ field.path }}: {{ field.value }}</li>
                    }
                  </ul>
                </div>
              }
            } @else {
              <mat-checkbox data-testid="document-sign-accept" [checked]="accepted()" (change)="accepted.set($event.checked)">
                {{ 'base_document.document.sign.accept' | transloco }}
              </mat-checkbox>
              <button mat-flat-button type="button" data-testid="document-sign-button" [disabled]="!accepted() || isSigning() || !dataReady()" (click)="onSign()">
                <mat-icon>draw</mat-icon>
                {{ 'base_document.document.sign.button' | transloco }}
              </button>
            }
            @if (dataProblem()) {
              <p class="pp-document-sign__error" role="alert" data-testid="document-sign-data-problem">{{ 'base_document.document.sign.data_missing' | transloco }}</p>
            }
            @if (signError(); as error) {
              <p class="pp-document-sign__error" role="alert">{{ error }}</p>
            }
          }

          <h3>{{ 'base_document.document.sign.signatures' | transloco }}</h3>
          @if (signatures().length === 0) {
            <p data-testid="document-sign-none">{{ 'base_document.document.sign.none' | transloco }}</p>
          } @else {
            <ul class="pp-document-sign__list">
              @for (signature of signatures(); track signature.id) {
                <li [attr.data-testid]="'document-signature-' + signature.id">
                  {{ signature.signedBy }} · {{ signature.signedAt | date: 'medium' }}
                  @if (subjectLabels()[signature.subjectId]; as label) {
                    · {{ label }}
                  } @else {
                    · {{ signature.subjectType }}
                  }
                  · r{{ signature.revision }}
                </li>
              }
            </ul>
          }
        </section>
      }
    </div>
  `,
  styles: [
    `
      .pp-document-sign {
        background-color: #ffffff;
        border-radius: 6px;
        padding: 16px 20px 24px;
      }
      .pp-document-sign__title {
        margin: 0 0 8px;
      }
      .pp-document-sign__panel {
        display: flex;
        flex-direction: column;
        align-items: flex-start;
        gap: 8px;
        margin-top: 24px;
        padding-top: 16px;
        border-top: 1px solid rgba(0, 0, 0, 0.12);
      }
      .pp-document-sign__done {
        display: flex;
        align-items: center;
        gap: 6px;
      }
      .pp-document-sign__error {
        color: #b00020;
      }
      .pp-document-sign__list {
        margin: 0;
        padding-left: 20px;
      }
    `,
  ],
})
export class DocumentSignTabComponent implements OnInit {
  /** Bound from the route's `:entityId` param, as on the Content tab. */
  readonly entityId = input.required<string>();
  /** Bound from the `subjectType` query parameter — see the class comment. */
  readonly subjectType = input<string | undefined>(undefined);
  /** Bound from the `subjectId` query parameter. */
  readonly subjectId = input<string | undefined>(undefined);

  private readonly documentService = inject(BaseDocumentService);
  private readonly store = inject(BaseDocumentStore);
  private readonly transloco = inject(TranslocoService);
  private readonly sessionUser = inject(SessionUser);
  private readonly injector = inject(Injector);
  private readonly dataContext = inject(DocumentDataContext);

  protected readonly locale = signal(this.transloco.getActiveLang());
  protected readonly blocks = signal<DocumentBlock[]>([]);
  protected readonly signatures = signal<DocumentSignature[]>([]);
  /** Readable names of the objects signed for, by id. */
  protected readonly subjectLabels = signal<Readonly<Record<string, string>>>({});
  protected readonly isLoading = signal(true);
  protected readonly notPublished = signal(false);
  protected readonly loadError = signal<string | undefined>(undefined);
  protected readonly accepted = signal(false);
  protected readonly isSigning = signal(false);
  protected readonly signError = signal<string | undefined>(undefined);
  /** The signature this page has just given, which the list does not hold until it is read again. */
  private readonly signedNow = signal<DocumentSignature | undefined>(undefined);
  /**
   * The signature of the signed-in user for this object — the one just given, or one the list already holds, so that
   * a reload shows "signed" rather than offering the button again. Recognised by the signer's id; a signature with
   * none (recorded before the server kept it) is nobody's in particular and is not taken for the user's.
   */
  protected readonly ownSignature = computed<DocumentSignature | undefined>(() => {
    const userId = this.sessionUser.userId();
    return this.signedNow() ?? (userId ? this.signatures().find((signature) => signature.signedById === userId) : undefined);
  });

  /** The record could not be read, or a required port has nothing to show: signing would be signing blanks. */
  protected readonly dataProblem = computed(() => this.dataContext.error() !== undefined || !this.dataContext.isComplete());
  protected readonly dataReady = computed(() => !this.dataContext.loading() && !this.dataProblem());
  /** The fields whose value is no longer what the signer was shown, with the value as signed. */
  protected readonly changedSinceSigned = computed(() => {
    const signed = this.ownSignature()?.fieldValues;
    if (!signed || !this.dataReady()) return [];
    const current = this.displayedValues();
    return Object.entries(signed)
      .filter(([path, value]) => path in current && current[path] !== value)
      .map(([path, value]) => ({ path, value }));
  });

  protected readonly title = computed(() => (this.store.currentEntity() as Document | undefined)?.title ?? '');
  protected readonly subject = computed<DocumentSignatureSubject | undefined>(() => {
    const subjectType = this.subjectType();
    const subjectId = this.subjectId();
    return subjectType && subjectId ? { subjectType, subjectId } : undefined;
  });

  ngOnInit(): void {
    this.store.setCurrentEntity(this.entityId());
    void this.load();
  }

  protected async onSign(): Promise<void> {
    const subject = this.subject();
    if (!subject) return;
    this.isSigning.set(true);
    this.signError.set(undefined);
    try {
      const signature = await this.documentService.sign(this.entityId(), subject, this.locale(), this.displayedValues());
      this.signedNow.set(signature);
      this.signatures.update((list) => [signature, ...list.filter((existing) => existing.id !== signature.id)]);
      void this.describeSubjects();
    } catch (error) {
      this.signError.set(messageOf(error));
    } finally {
      this.isSigning.set(false);
    }
  }

  private async load(): Promise<void> {
    try {
      await this.loadPublishedContent();
      if (!this.notPublished()) {
        await this.bindData();
        this.signatures.set(await this.documentService.listSignatures(this.entityId(), this.subject()));
        void this.describeSubjects();
      }
    } catch (error) {
      this.loadError.set(messageOf(error));
    } finally {
      this.isLoading.set(false);
    }
  }

  /**
   * Fills the document's input ports with the object it is signed for: each `ENTITY_REF` port of the subject's type
   * gets the subject's id, every other port its default. Without a subject there is nothing to fill them with.
   */
  private async bindData(): Promise<void> {
    const subject = this.subject();
    if (!subject) return;
    const document = await firstValueFrom(this.documentService.findById(this.entityId()));
    const ports = (document as Document | undefined)?.inputPorts ?? [];
    if (ports.length === 0) return;
    const registry = this.injector.get(EntityDefinitionRegistry);
    const values: Record<string, string> = {};
    for (const port of ports.filter((candidate) => candidate.type === PortType.ENTITY_REF)) {
      const definition = await registry.byName(port.entityType);
      const names = [port.entityType, definition?.code, definition?.name].map((name) => name?.toLowerCase());
      if (names.includes(subject.subjectType.toLowerCase())) values[port.name] = subject.subjectId;
    }
    await this.dataContext.bind(ports, values);
  }

  private async describeSubjects(): Promise<void> {
    const unnamed = new Map(
      this.signatures()
        .filter((signature) => !(signature.subjectId in this.subjectLabels()))
        .map((signature) => [signature.subjectId, signature.subjectType]),
    );
    await Promise.all(
      [...unnamed].map(async ([id, type]) => {
        const label = await this.dataContext.describeObject(type, id);
        if (label) this.subjectLabels.update((labels) => ({ ...labels, [id]: label }));
      }),
    );
  }

  /** Every data field of the published content, formatted as its node shows it. */
  private displayedValues(): Record<string, string> {
    const values: Record<string, string> = {};
    const visit = (node: unknown): void => {
      if (Array.isArray(node)) return node.forEach(visit);
      if (!node || typeof node !== 'object') return;
      const { type, attrs, content } = node as { type?: string; attrs?: { path?: string; format?: string }; content?: unknown };
      if (type === DATA_FIELD_NODE && attrs?.path) values[attrs.path] = formatValue(this.dataContext.resolve(attrs.path), attrs.format ?? 'text', this.locale());
      visit(content);
    };
    this.blocks().forEach((block) => visit(block.content));
    return values;
  }

  /**
   * The published translation in the UI language, else in the document's source locale — the same fallback
   * the public read makes, so a reader whose language is not translated yet still has something to sign.
   */
  private async loadPublishedContent(): Promise<void> {
    for (const locale of this.candidateLocales()) {
      try {
        const translation = await this.documentService.getTranslation(this.entityId(), locale, false);
        this.locale.set(locale);
        this.blocks.set(translation.blocks ?? []);
        return;
      } catch (error) {
        if (!(error instanceof HttpErrorResponse && error.status === 404)) throw error;
      }
    }
    this.notPublished.set(true);
  }

  private candidateLocales(): string[] {
    const sourceLocale = (this.store.currentEntity() as Document | undefined)?.sourceLocale;
    const active = this.transloco.getActiveLang();
    return sourceLocale && sourceLocale !== active ? [active, sourceLocale] : [active];
  }
}

function messageOf(error: unknown): string {
  if (error instanceof HttpErrorResponse) return error.error?.errorText ?? error.message;
  return error instanceof Error ? error.message : String(error);
}
