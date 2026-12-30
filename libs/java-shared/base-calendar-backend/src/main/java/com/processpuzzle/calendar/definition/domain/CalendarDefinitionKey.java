package com.processpuzzle.calendar.definition.domain;

import com.processpuzzle.core.definition.Channel;
import java.io.Serializable;
import java.util.Objects;

/**
 * Composite primary key of {@link CalendarDefinition}: an owner, definition key and channel. The owner key
 * encodes its scope so organization and starter identities cannot collide in the legacy primary-key column.
 * A plain mutable class rather than a record, because an {@code @IdClass} needs a public no-arg constructor.
 */
public class CalendarDefinitionKey implements Serializable {

    private static final long serialVersionUID = 1L;

    private String ownerKey;
    private String definitionKey;
    private Channel channel;

    public CalendarDefinitionKey() {
        // required by JPA
    }

    /** Compatibility constructor for an organization-owned definition key. */
    public CalendarDefinitionKey(String orgKey, String definitionKey, Channel channel) {
        this(CalendarDefinitionOwnerScope.ORG, orgKey, definitionKey, channel);
    }

    public CalendarDefinitionKey(CalendarDefinitionOwnerScope ownerScope, String ownerId,
                                 String definitionKey, Channel channel) {
        this.ownerKey = ownerScope.storageKey(ownerId);
        this.definitionKey = definitionKey;
        this.channel = channel;
    }

    public static CalendarDefinitionKey forStarter(String starterId, String definitionKey, Channel channel) {
        return new CalendarDefinitionKey(CalendarDefinitionOwnerScope.STARTER, starterId, definitionKey, channel);
    }

    public String getOwnerKey() {
        return ownerKey;
    }

    public void setOwnerKey(String ownerKey) {
        this.ownerKey = ownerKey;
    }

    public String getDefinitionKey() {
        return definitionKey;
    }

    public void setDefinitionKey(String definitionKey) {
        this.definitionKey = definitionKey;
    }

    public Channel getChannel() {
        return channel;
    }

    public void setChannel(Channel channel) {
        this.channel = channel;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof CalendarDefinitionKey that)) {
            return false;
        }
        return Objects.equals(ownerKey, that.ownerKey) && Objects.equals(definitionKey, that.definitionKey) && channel == that.channel;
    }

    @Override
    public int hashCode() {
        return Objects.hash(ownerKey, definitionKey, channel);
    }

    @Override
    public String toString() {
        return ownerKey + "/" + definitionKey + "/" + channel;
    }
}
