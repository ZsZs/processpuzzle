import { describe, expect, it } from 'vitest';
import { platformRootOf } from './service-root';

describe('platformRootOf', () => {
  it('swaps the organization key of the service root for the reserved one', () => {
    expect(platformRootOf('https://api.example.com/organizations/acme')).toBe('https://api.example.com/organizations/_global');
    expect(platformRootOf('/api/organizations/acme/')).toBe('/api/organizations/_global');
  });

  it('has no platform root where the service root is not organization-scoped', () => {
    expect(platformRootOf('http://localhost:3000')).toBe('');
    expect(platformRootOf('')).toBe('');
  });
});
