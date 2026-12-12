// eslint-disable-next-line @nx/enforce-module-boundaries
import { ArtifactAttr, BaseEntityMapper, EntityComment, getEnumKeyByValue, type GeoLocation, type PostalAddress, getEnumValueByKey } from '@processpuzzle/base-entity';
import { TestEntity, TestEntityOptions, TestEnum } from './test-entity';
import { inject, Injectable } from '@angular/core';
import { EmbeddedComponentMapper } from '../embedded-component/embedded-component.mapper';
import { RelatedEntityMapper } from '../related-entity/related-entity.mapper';

interface TestEntityDto {
  id?: string;
  name?: string;
  description?: string;
  boolean?: boolean;
  number?: number;
  date?: Date;
  lookup?: string;
  documentId?: string;
  enumValue?: number;
  artifact?: ArtifactAttr;
  attachments?: ArtifactAttr[];
  tags?: string[];
  components?: Array<string | { id?: string }>;
  embeddedComponents?: unknown[];
  relatedEntities?: unknown[];
  additionalProperties?: Record<string, string>;
  comments?: EntityComment[];
  address?: PostalAddress;
  location?: GeoLocation;
}

@Injectable({ providedIn: 'root' })
export class TestEntityMapper implements BaseEntityMapper<TestEntity> {
  private readonly embeddedComponentMapper = inject(EmbeddedComponentMapper);
  private readonly relatedEntityMapper = inject(RelatedEntityMapper);

  fromDto(dto: unknown): TestEntity {
    const source = dto as TestEntityDto;
    const options: TestEntityOptions = {
      id: source.id,
      name: source.name,
      description: source.description,
      boolean: source.boolean,
      number: source.number,
      date: source.date,
      lookup: source.lookup,
      documentId: source.documentId,
      enumValue: source.enumValue === undefined ? undefined : getEnumKeyByValue<TestEnum>(TestEnum, source.enumValue),
      artifact: source.artifact,
      attachments: source.attachments,
      tags: source.tags,
      // Components are referenced by id: their payload belongs to the `test-entity-component` endpoint.
      components: source.components?.map((component) => (typeof component === 'string' ? component : component.id)).filter((id): id is string => id !== undefined),
      // Embedded components arrive whole, inside this payload.
      embeddedComponents: source.embeddedComponents?.map((embeddedComponent) => this.embeddedComponentMapper.fromDto(embeddedComponent)),
      relatedEntities: source.relatedEntities?.map((relatedEntity) => this.relatedEntityMapper.fromDto(relatedEntity)),
      additionalProperties: source.additionalProperties,
      comments: source.comments,
      address: source.address,
      location: source.location,
    };
    return new TestEntity(options);
  }

  toDto(entity: TestEntity): unknown {
    const dto = { ...entity };

    // `fromDto` stores the enum *key*, so the round trip goes back through the key, whatever its declared type says.
    return { ...dto, enumValue: getEnumValueByKey<TestEnum>(TestEnum, String(dto.enumValue)) };
  }
}
