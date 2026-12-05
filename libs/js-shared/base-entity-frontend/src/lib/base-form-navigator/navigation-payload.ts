export enum NavigatorCommand {
  SELECT_OR_CREATE = 'SelectOrCreate',
  EDIT = 'Edit',
}

export interface NavigationPayload {
  command: NavigatorCommand;
  attrName?: string;
  /** The day (ISO) the records picked from the list must be valid on — the picking record's day, for a type with validity. */
  asOf?: string;
  payload?: object;
  context?: unknown;
}
