package com.processpuzzle.app.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The saved arrangement of one view of the model map — where its elements sit — of one organization.
 *
 * Purely presentational and shared by the organization, which is what distinguishes it from a browser-local
 * arrangement. It is not a definition: it has no draft and released copies and is not carried by a release,
 * an export or a starter, because a layout names elements by their map ids and means nothing in another
 * organization. The column is called `view_key` because `view` is reserved in SQL.
 */
@Getter
@Entity
@Table(name = "model_map_layouts")
@IdClass(ModelMapLayoutKey.class)
public class ModelMapLayout {

    @Id
    @Column(name = "org_key", length = 63)
    private String orgKey;

    @Id
    @Column(name = "view_key", length = 100)
    private String viewKey;

    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Convert(converter = ModelMapPositionsConverter.class)
    @Column(nullable = false)
    private List<ModelMapPosition> positions = new ArrayList<>();

    @Version
    private Long version;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    protected ModelMapLayout() {
        // required by JPA
    }

    public ModelMapLayout(String orgKey, String viewKey, List<ModelMapPosition> positions) {
        this.orgKey = orgKey;
        this.viewKey = viewKey;
        replacePositions(positions);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /**
     * Replaces the whole arrangement. Two rows for one element cannot both be right, so the later one wins and
     * the order of first appearance is kept.
     */
    public final void replacePositions(List<ModelMapPosition> replacement) {
        Map<String, ModelMapPosition> byElement = new LinkedHashMap<>();
        if (replacement != null) {
            replacement.forEach(position -> byElement.put(position.elementId(), position));
        }
        this.positions = new ArrayList<>(byElement.values());
    }
}
