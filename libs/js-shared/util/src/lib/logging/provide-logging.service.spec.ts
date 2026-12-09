import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { NGXLogger } from 'ngx-logger';
import { describe, expect, it } from 'vitest';
import { provideLoggingService } from './provide-logging.service';

describe('provideLoggingService', () => {
  it('enables source-map-backed source details for trace console logging', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideLoggingService({
          level: 'trace',
          serverLogLevel: 'none',
        }),
      ],
    });

    const loggerConfig = TestBed.inject(NGXLogger).getConfigSnapshot();

    expect(loggerConfig.level).toBe(0);
    expect(loggerConfig.enableSourceMaps).toBe(true);
    expect(loggerConfig.disableFileDetails).toBe(false);
  });

  it('enables source-map-backed source details for trace server logging', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideLoggingService({
          level: 'info',
          serverLogLevel: 'trace',
          serverLoggingUrl: '/api/logs',
        }),
      ],
    });

    const loggerConfig = TestBed.inject(NGXLogger).getConfigSnapshot();

    expect(loggerConfig.level).toBe(2);
    expect(loggerConfig.serverLogLevel).toBe(0);
    expect(loggerConfig.enableSourceMaps).toBe(true);
    expect(loggerConfig.disableFileDetails).toBe(false);
  });

  it('keeps source map lookup disabled below trace', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideLoggingService({
          level: 'debug',
          serverLogLevel: 'error',
          serverLoggingUrl: '/api/logs',
        }),
      ],
    });

    const loggerConfig = TestBed.inject(NGXLogger).getConfigSnapshot();

    expect(loggerConfig.level).toBe(1);
    expect(loggerConfig.serverLogLevel).toBe(5);
    expect(loggerConfig.enableSourceMaps).toBe(false);
    expect(loggerConfig.disableFileDetails).toBe(false);
  });

  it.each([
    ['none', 7],
    ['log', 3],
    ['warn', 4],
    ['fatal', 6],
  ] as const)('maps %s logging level to numeric value %i', (level, expected) => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideLoggingService({
          level,
          serverLogLevel: 'none',
        }),
      ],
    });

    const loggerConfig = TestBed.inject(NGXLogger).getConfigSnapshot();

    expect(loggerConfig.level).toBe(expected);
  });

  it('omits serverLoggingUrl when server logging is disabled', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideLoggingService({
          level: 'info',
          serverLogLevel: 'none',
          serverLoggingUrl: '/api/logs',
        }),
      ],
    });

    const loggerConfig = TestBed.inject(NGXLogger).getConfigSnapshot();

    expect(loggerConfig.serverLoggingUrl).toBeUndefined();
  });
});
