/**
 * What base-calendar needs from outside itself for its definitions: the host application implements these and names
 * the implementations in its composition root. Exposed as {@code calendar :: port} for that reason, like the entry ports.
 */
@NamedInterface("definition-port")
package com.processpuzzle.calendar.definition.usecases.outbound;

import org.springframework.modulith.NamedInterface;
