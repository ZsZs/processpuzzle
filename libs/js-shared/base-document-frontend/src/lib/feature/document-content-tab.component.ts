import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { TranslocoPipe, TranslocoService } from '@jsverse/transloco';
import { httpErrorId, httpErrorMessage } from '@processpuzzle/util';
import { BaseDocumentStore } from '../domain/base-document.store';
import { BaseDocumentService } from '../domain/base-document.service';
import { DOCUMENT_SOURCE_LOCALES, DOCUMENT_TRANSLATION_NOT_FOUND_ERROR_ID, Document, DocumentBlock, DocumentStatus } from '../domain/base-document';
import { DocumentEditorComponent } from './document-editor/document-editor.component';

const DOCUMENT_LANGUAGE_NAMES: Record<(typeof DOCUMENT_SOURCE_LOCALES)[number], string> = {
  en: 'English',
  de: 'Deutsch',
  es: 'Español',
  fr: 'Français',
  hu: 'Magyar',
};

/**
 * The Content tab's screen, mounted at `document/<id>/content` by `BASE_DOCUMENT_ROUTES` — a sibling of the
 * generic Details form rather than something stacked under it, which is what the `extraTabs` hook on
 * `BaseEntityDescriptor` exists for.
 *
 * Fetches the selected translation instead of reading blocks off the entity in `BaseDocumentStore`: the
 * contract gives a document no root block list, and the store loads through `listDocuments`, whose
 * `DocumentSummary` carries no content at all. So the blocks shown here can only come from
 * `getDocumentTranslation`, and they are per locale.
 */
@Component({
  selector: 'pp-document-content-tab',
  standalone: true,
  imports: [DocumentEditorComponent, MatButton, TranslocoPipe],
  template: `
    <div class="pp-document-content">
      <div class="pp-document-content__toolbar" role="toolbar">
        <label for="document-content-locale">{{ 'base_document.document.content.language' | transloco }}</label>
        <select id="document-content-locale" data-testid="document-content-locale" [value]="locale()" (change)="onLocaleChange($event)">
          @for (language of supportedLanguages; track language.locale) {
            <option [value]="language.locale">{{ language.label }}</option>
          }
        </select>
        <button
          mat-flat-button
          type="button"
          data-testid="document-publish"
          [disabled]="isLoading() || isPublishing() || !translationExists()"
          (click)="onPublish()"
        >
          {{ isPublishing() ? ('base_document.document.content.publishing' | transloco) : ('base_document.document.content.publish' | transloco) }}
        </button>
        @if (!isLoading() && !loadError()) {
          <span class="pp-document-content__status" data-testid="document-publication-status" role="status" [attr.data-status]="publicationStatus() ?? ''">
            {{ 'base_document.document.content.status.label' | transloco }}: {{ publicationStatusTranslationKey() | transloco }}
          </span>
        }
      </div>
      @if (publishSuccess()) {
        <p role="status">{{ 'base_document.document.content.published' | transloco }}</p>
      }
      @if (publishError(); as error) {
        <p role="alert">{{ error }}</p>
      }
      @if (isLoading()) {
        <p>{{ 'base_document.document.content.loading' | transloco }}</p>
      } @else if (loadError(); as error) {
        <p role="alert">{{ error }}</p>
      } @else {
        <h2 class="pp-document-content__title">{{ title() }}</h2>
        <pp-document-editor
          [documentId]="entityId()"
          [locale]="locale()"
          [blocks]="blocks()"
          [translationExists]="translationExists()"
          [inputPorts]="inputPorts()"
          (translationCreated)="onTranslationCreated()"
          (contentChanged)="onContentChanged()"
        />
      }
    </div>
  `,
  styles: [
    `
      /* The reading/writing surface, matching the status bar above it — same white, same corner radius. */
      .pp-document-content {
        background-color: #ffffff;
        border-radius: 6px;
        padding: 16px 20px 24px;
      }
      .pp-document-content__toolbar {
        display: flex;
        align-items: center;
        gap: 12px;
        margin-bottom: 16px;
      }
      .pp-document-content__toolbar label {
        font-weight: 500;
      }
      .pp-document-content__toolbar select {
        min-width: 120px;
        padding: 8px;
      }
      .pp-document-content__status {
        margin-left: auto;
      }
      .pp-document-content__title {
        margin: 0 0 8px;
      }
      .pp-document-content > p {
        margin: 0;
      }
    `,
  ],
})
export class DocumentContentTabComponent implements OnInit {
  /**
   * Bound from the route's `:entityId` param by `withComponentInputBinding()`, the same way
   * `BaseEntityFormComponent` receives it — so a deep link and a reload resolve the same document as a
   * click through the tab does.
   */
  readonly entityId = input.required<string>();

  private readonly documentService = inject(BaseDocumentService);
  private readonly store = inject(BaseDocumentStore);
  private readonly transloco = inject(TranslocoService);

  /** Native labels for every locale the document contract supports. */
  protected readonly supportedLanguages = DOCUMENT_SOURCE_LOCALES.map((locale) => ({ locale, label: DOCUMENT_LANGUAGE_NAMES[locale] }));
  /** The selected content locale, defaulting to the active UI language when the document supports it. */
  protected readonly locale = signal(this.initialLocale());
  protected readonly blocks = signal<DocumentBlock[]>([]);
  protected readonly isLoading = signal(true);
  protected readonly loadError = signal<string | undefined>(undefined);
  protected readonly isPublishing = signal(false);
  protected readonly publishError = signal<string | undefined>(undefined);
  protected readonly publishSuccess = signal(false);
  protected readonly publicationStatus = signal<DocumentStatus | undefined>(undefined);
  protected readonly publicationStatusTranslationKey = computed(() => {
    switch (this.publicationStatus()) {
      case DocumentStatus.DRAFT:
        return 'base_document.document.content.status.draft';
      case DocumentStatus.PUBLISHED:
        return 'base_document.document.content.status.published';
      case DocumentStatus.PUBLISHED_WITH_DRAFT_CHANGES:
        return 'base_document.document.content.status.published_with_draft_changes';
      default:
        return 'base_document.document.content.status.not_created';
    }
  });
  /** False when the fetch 404s: the locale has no draft yet, and the first append has to create one. */
  protected readonly translationExists = signal(true);
  private loadGeneration = 0;

  protected readonly title = computed(() => (this.store.currentEntity() as Document | undefined)?.title ?? '');
  protected readonly inputPorts = computed(() => (this.store.currentEntity() as Document | undefined)?.inputPorts ?? []);

  ngOnInit(): void {
    // Also sets the current entity, so the tab bar's Details link stays enabled and the status bar keeps
    // naming the record — arriving here directly, nothing else has selected it.
    this.store.setCurrentEntity(this.entityId());
    void this.loadTranslation(this.locale());
  }

  protected onLocaleChange(event: Event): void {
    const locale = (event.target as HTMLSelectElement).value;
    if (!DOCUMENT_SOURCE_LOCALES.some((supportedLocale) => supportedLocale === locale) || locale === this.locale()) return;

    this.locale.set(locale);
    this.publishSuccess.set(false);
    this.publishError.set(undefined);
    void this.loadTranslation(locale);
  }

  protected onTranslationCreated(): void {
    this.translationExists.set(true);
    this.publicationStatus.set(DocumentStatus.DRAFT);
  }

  protected onContentChanged(): void {
    if (this.publicationStatus() === DocumentStatus.PUBLISHED) {
      this.publicationStatus.set(DocumentStatus.PUBLISHED_WITH_DRAFT_CHANGES);
    }
  }

  protected async onPublish(): Promise<void> {
    if (this.isPublishing() || this.isLoading() || !this.translationExists()) return;

    this.isPublishing.set(true);
    this.publishError.set(undefined);
    this.publishSuccess.set(false);
    try {
      const translation = await this.documentService.publishTranslation(this.entityId(), this.locale());
      this.publicationStatus.set(translation.status);
      this.publishSuccess.set(true);
    } catch (error) {
      this.publishError.set(error instanceof Error ? error.message : String(error));
    } finally {
      this.isPublishing.set(false);
    }
  }

  private initialLocale(): string {
    const activeLocale = this.transloco.getActiveLang();
    return DOCUMENT_SOURCE_LOCALES.find((locale) => locale === activeLocale) ?? DOCUMENT_SOURCE_LOCALES[0];
  }

  private async loadTranslation(locale: string): Promise<void> {
    const generation = ++this.loadGeneration;
    this.isLoading.set(true);
    this.loadError.set(undefined);
    this.publishError.set(undefined);
    this.translationExists.set(false);
    this.publicationStatus.set(undefined);

    try {
      const translation = await this.documentService.getTranslation(this.entityId(), locale);
      if (generation !== this.loadGeneration) return;
      this.blocks.set(translation.blocks ?? []);
      this.translationExists.set(true);
      this.publicationStatus.set(translation.status);
    } catch (error) {
      if (generation !== this.loadGeneration) return;
      // Only the translation-specific 404 means this locale is new. Other 404s (for example, an unreadable or
      // missing document) and all other failures must remain visible as errors.
      if (error instanceof HttpErrorResponse && error.status === 404 && httpErrorId(error) === DOCUMENT_TRANSLATION_NOT_FOUND_ERROR_ID) {
        this.blocks.set([]);
        this.translationExists.set(false);
        this.publishSuccess.set(false);
      } else {
        this.loadError.set(httpErrorMessage(error));
      }
    } finally {
      if (generation === this.loadGeneration) this.isLoading.set(false);
    }
  }
}
