import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { MarkdownComponent } from 'ngx-markdown';
import { TranslocoDirective } from '@jsverse/transloco';

const README_ROOT = 'https://raw.githubusercontent.com/ZsZs/processpuzzle/refs/heads/develop';

/** Overview of the Replay section: a short introduction, then the library's README. */
@Component({
  selector: 'base-replay-overview',
  standalone: true,
  imports: [CommonModule, MarkdownComponent, TranslocoDirective],
  template: `
    <ng-container *transloco="let t; prefix: 'base-replay'">
      <section class="intro">
        <h2>{{ t('intro_heading') }}</h2>
        <p>{{ t('intro_paragraph_1') }}</p>
        <p>{{ t('intro_paragraph_2') }}</p>
        <ul>
          <li><strong>&#64;processpuzzle/base-replay</strong> — {{ t('intro_frontend_desc') }}</li>
        </ul>
      </section>

      <section>
        <h2>{{ t('frontend_heading') }}</h2>
        <markdown clipboard mermaid ngPreserveWhitespaces [src]="frontendReadme"></markdown>
      </section>
    </ng-container>
  `,
  styles: `
    section {
      padding: 16px;
      max-width: 900px;
    }
    /* The README renders inside MarkdownComponent's own view — see base-states' overview for why ::ng-deep. */
    :host ::ng-deep markdown h1 {
      font-size: 1.25rem;
      margin: 0 0 8px;
    }
    :host ::ng-deep markdown h2 {
      font-size: 1.1rem;
    }
  `,
})
export class OverviewComponent {
  protected readonly frontendReadme = `${README_ROOT}/libs/js-shared/base-replay-frontend/README.md`;
}
