import { EnvironmentProviders, importProvidersFrom } from '@angular/core';
import { type INGXLoggerConfig, LoggerModule, NgxLoggerLevel } from 'ngx-logger';
import { LoggingConfiguration } from './logging.service';

type LoggingLevel = LoggingConfiguration['level'];

function mapLoggerLevel(level: LoggingLevel): INGXLoggerConfig['level'] {
  switch (level) {
    case 'none':
      return NgxLoggerLevel.OFF;
    case 'trace':
      return NgxLoggerLevel.TRACE;
    case 'debug':
      return NgxLoggerLevel.DEBUG;
    case 'info':
      return NgxLoggerLevel.INFO;
    case 'log':
      return NgxLoggerLevel.LOG;
    case 'warn':
      return NgxLoggerLevel.WARN;
    case 'error':
      return NgxLoggerLevel.ERROR;
    case 'fatal':
      return NgxLoggerLevel.FATAL;
  }
}

export function provideLogger(config: INGXLoggerConfig): EnvironmentProviders {
  return importProvidersFrom(LoggerModule.forRoot(config));
}

export function provideLoggingService(config: LoggingConfiguration): EnvironmentProviders {
  const sourceDetailsEnabled = config.level === 'trace' || config.serverLogLevel === 'trace';

  return provideLogger({
    level: mapLoggerLevel(config.level),
    disableConsoleLogging: false,
    disableFileDetails: false,
    enableSourceMaps: sourceDetailsEnabled,
    serverLogLevel: mapLoggerLevel(config.serverLogLevel),
    serverLoggingUrl: config.serverLogLevel === 'none' ? undefined : config.serverLoggingUrl,
  });
}
