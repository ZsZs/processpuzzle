import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';
import { ContextBreadcrumbComponent } from './context-breadcrumb.component';

@Component({ selector: 'pp-working-context-crumbs', template: '<span data-testid="crumbs-stub"></span>' })
class WorkingContextCrumbsStub {}

describe('ContextBreadcrumbComponent', () => {
  it('places the working-context crumbs, and shows nothing of its own', () => {
    TestBed.overrideComponent(ContextBreadcrumbComponent, { set: { imports: [WorkingContextCrumbsStub] } });
    const fixture = TestBed.createComponent(ContextBreadcrumbComponent);
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('[data-testid="crumbs-stub"]')).not.toBeNull();
    expect(fixture.nativeElement.textContent.trim()).toBe('');
  });
});
