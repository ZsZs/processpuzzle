package com.processpuzzle.document.adapter.inbound;

import com.processpuzzle.core.logging.LogClass;
import com.processpuzzle.document.api.BaseDocumentApi;
import com.processpuzzle.document.model.Document;
import com.processpuzzle.document.model.DocumentBlock;
import com.processpuzzle.document.model.DocumentBlockInput;
import com.processpuzzle.document.model.DocumentInput;
import com.processpuzzle.document.model.DocumentPropertiesInput;
import com.processpuzzle.document.model.DocumentSignature;
import com.processpuzzle.document.model.DocumentSignatureInput;
import com.processpuzzle.document.model.DocumentTranslation;
import com.processpuzzle.document.model.PageOfDocumentSignature;
import com.processpuzzle.document.model.DocumentTranslationInput;
import com.processpuzzle.document.model.DocumentTranslationSummary;
import com.processpuzzle.document.model.PageOfDocumentSummary;
import com.processpuzzle.document.model.PublishedContent;
import com.processpuzzle.document.model.ReorderBlocksRequest;
import com.processpuzzle.document.model.ValidationResult;
import com.processpuzzle.document.usecase.AddDocumentTranslation;
import com.processpuzzle.document.usecase.ArchiveDocument;
import com.processpuzzle.document.usecase.AttachSignedPdf;
import com.processpuzzle.document.usecase.FindIssuedDocuments;
import com.processpuzzle.document.usecase.AppendDocumentBlock;
import com.processpuzzle.document.usecase.CreateDocument;
import com.processpuzzle.document.usecase.DeleteDocument;
import com.processpuzzle.document.usecase.DeleteDocumentBlock;
import com.processpuzzle.document.usecase.DiscardDocumentDraft;
import com.processpuzzle.document.usecase.DocumentDetails;
import com.processpuzzle.document.usecase.ExportDocument;
import com.processpuzzle.document.usecase.FindAllDocuments;
import com.processpuzzle.document.usecase.FindDocument;
import com.processpuzzle.document.usecase.FindDocumentSignatures;
import com.processpuzzle.document.usecase.FindDocumentTranslations;
import com.processpuzzle.document.usecase.FindPublishedContent;
import com.processpuzzle.document.usecase.ImportDocuments;
import com.processpuzzle.document.usecase.PublishDocumentTranslation;
import com.processpuzzle.document.usecase.RemoveDocumentTranslation;
import com.processpuzzle.document.usecase.ReorderDocumentBlocks;
import com.processpuzzle.document.usecase.SignDocument;
import com.processpuzzle.document.usecase.ReplaceDocumentBlock;
import com.processpuzzle.document.usecase.UnpublishDocumentTranslation;
import com.processpuzzle.document.usecase.UpdateDocument;
import com.processpuzzle.document.usecase.UpdateDocumentProperties;
import com.processpuzzle.document.usecase.service.DocumentStorage;
import com.processpuzzle.document.usecase.ValidateDocument;
import com.processpuzzle.shared.model.ImportResult;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * A thin delegator over the use cases; paths and verbs live in base-document-api.yaml, which
 * generates {@link BaseDocumentApi}.
 *
 * <p>The generated {@code documentId} is a {@link UUID} while the use cases take the canonical
 * string — see {@code DocumentMapper} for why the domain stores a string — so every method that
 * takes an id calls {@code toString()} on the way in. Requests are mapped before entering use cases.
 */
@RestController
@LogClass
public class DocumentEndpoint implements BaseDocumentApi {

    private final CreateDocument createDocument;
    private final UpdateDocument updateDocument;
    private final UpdateDocumentProperties updateDocumentProperties;
    private final DeleteDocument deleteDocument;
    private final FindDocument findDocument;
    private final FindAllDocuments findAllDocuments;
    private final FindDocumentTranslations findDocumentTranslations;
    private final AddDocumentTranslation addDocumentTranslation;
    private final RemoveDocumentTranslation removeDocumentTranslation;
    private final PublishDocumentTranslation publishDocumentTranslation;
    private final UnpublishDocumentTranslation unpublishDocumentTranslation;
    private final DiscardDocumentDraft discardDocumentDraft;
    private final FindPublishedContent findPublishedContent;
    private final AppendDocumentBlock appendDocumentBlock;
    private final ReplaceDocumentBlock replaceDocumentBlock;
    private final DeleteDocumentBlock deleteDocumentBlock;
    private final ReorderDocumentBlocks reorderDocumentBlocks;
    private final ValidateDocument validateDocument;
    private final ImportDocuments importDocuments;
    private final ExportDocument exportDocument;
    private final SignDocument signDocument;
    private final FindDocumentSignatures findDocumentSignatures;
    private final AttachSignedPdf attachSignedPdf;
    private final FindIssuedDocuments findIssuedDocuments;
    private final ArchiveDocument archiveDocument;
    private final DocumentMapper mapper;
    private final DocumentYamlCodec yaml;
    private final DocumentStorage storage;

    @SuppressWarnings("java:S107") // one constructor parameter per use case; the alternative is a service locator
    public DocumentEndpoint(CreateDocument createDocument,
                            UpdateDocument updateDocument,
                            UpdateDocumentProperties updateDocumentProperties,
                            DeleteDocument deleteDocument,
                            FindDocument findDocument,
                            FindAllDocuments findAllDocuments,
                            FindDocumentTranslations findDocumentTranslations,
                            AddDocumentTranslation addDocumentTranslation,
                            RemoveDocumentTranslation removeDocumentTranslation,
                            PublishDocumentTranslation publishDocumentTranslation,
                            UnpublishDocumentTranslation unpublishDocumentTranslation,
                            DiscardDocumentDraft discardDocumentDraft,
                            FindPublishedContent findPublishedContent,
                            AppendDocumentBlock appendDocumentBlock,
                            ReplaceDocumentBlock replaceDocumentBlock,
                            DeleteDocumentBlock deleteDocumentBlock,
                            ReorderDocumentBlocks reorderDocumentBlocks,
                            ValidateDocument validateDocument,
                            ImportDocuments importDocuments,
                            ExportDocument exportDocument,
                            SignDocument signDocument,
                            FindDocumentSignatures findDocumentSignatures,
                            AttachSignedPdf attachSignedPdf,
                            FindIssuedDocuments findIssuedDocuments,
                            ArchiveDocument archiveDocument,
                            DocumentMapper mapper,
                            DocumentYamlCodec yaml,
                            DocumentStorage storage) {
        this.createDocument = createDocument;
        this.updateDocument = updateDocument;
        this.updateDocumentProperties = updateDocumentProperties;
        this.deleteDocument = deleteDocument;
        this.findDocument = findDocument;
        this.findAllDocuments = findAllDocuments;
        this.findDocumentTranslations = findDocumentTranslations;
        this.addDocumentTranslation = addDocumentTranslation;
        this.removeDocumentTranslation = removeDocumentTranslation;
        this.publishDocumentTranslation = publishDocumentTranslation;
        this.unpublishDocumentTranslation = unpublishDocumentTranslation;
        this.discardDocumentDraft = discardDocumentDraft;
        this.findPublishedContent = findPublishedContent;
        this.appendDocumentBlock = appendDocumentBlock;
        this.replaceDocumentBlock = replaceDocumentBlock;
        this.deleteDocumentBlock = deleteDocumentBlock;
        this.reorderDocumentBlocks = reorderDocumentBlocks;
        this.validateDocument = validateDocument;
        this.importDocuments = importDocuments;
        this.exportDocument = exportDocument;
        this.signDocument = signDocument;
        this.findDocumentSignatures = findDocumentSignatures;
        this.attachSignedPdf = attachSignedPdf;
        this.findIssuedDocuments = findIssuedDocuments;
        this.archiveDocument = archiveDocument;
        this.mapper = mapper;
        this.yaml = yaml;
        this.storage = storage;
    }

    /** The key the document is stored under for this caller: its own, or the common of a document it owns. */
    private String at(String orgKey, UUID documentId) {
        return storage.storageOrgKey(orgKey, documentId.toString());
    }

    // ── Documents ───────────────────────────────────────────────

    @Override
    public ResponseEntity<PageOfDocumentSummary> listDocuments(String orgKey, String where, String order,
                                                               Integer page, Integer size) {
        FindAllDocuments.Result result = findAllDocuments.execute(orgKey, where, order, page, size);
        return ResponseEntity.ok(mapper.toModel(result.page(), result.statesByDocumentId()));
    }

    @Override
    public ResponseEntity<Document> createDocument(String orgKey, DocumentInput documentInput) {
        return ResponseEntity.status(HttpStatus.CREATED).body(toModel(createDocument.execute(orgKey, mapper.toCommand(documentInput))));
    }

    @Override
    public ResponseEntity<Document> getDocument(String orgKey, UUID documentId, String locale, Boolean draft) {
        return ResponseEntity.ok(toModel(
                findDocument.execute(at(orgKey, documentId), documentId.toString(), locale, Boolean.TRUE.equals(draft))));
    }

    @Override
    public ResponseEntity<Document> updateDocument(String orgKey, UUID documentId, DocumentInput documentInput) {
        return ResponseEntity.ok(toModel(updateDocument.execute(at(orgKey, documentId), documentId.toString(), mapper.toCommand(documentInput))));
    }

    @Override
    public ResponseEntity<Document> updateDocumentProperties(String orgKey, UUID documentId,
                                                             DocumentPropertiesInput documentPropertiesInput) {
        return ResponseEntity.ok(toModel(
                updateDocumentProperties.execute(at(orgKey, documentId), documentId.toString(), mapper.toCommand(documentPropertiesInput))));
    }

    @Override
    public ResponseEntity<Void> deleteDocument(String orgKey, UUID documentId) {
        deleteDocument.execute(at(orgKey, documentId), documentId.toString());
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Document> archiveDocument(String orgKey, UUID documentId) {
        return ResponseEntity.ok(toModel(archiveDocument.execute(at(orgKey, documentId), documentId.toString())));
    }

    // ── Translations ────────────────────────────────────────────

    @Override
    public ResponseEntity<List<DocumentTranslationSummary>> listDocumentTranslations(String orgKey, UUID documentId) {
        return ResponseEntity.ok(findDocumentTranslations.executeAll(at(orgKey, documentId), documentId.toString()).stream()
                .map(mapper::toTranslationSummaryModel)
                .toList());
    }

    @Override
    public ResponseEntity<DocumentTranslation> addDocumentTranslation(String orgKey, UUID documentId,
                                                                      DocumentTranslationInput input) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toTranslationModel(
                addDocumentTranslation.execute(at(orgKey, documentId), documentId.toString(), mapper.toCommand(input))));
    }

    @Override
    public ResponseEntity<DocumentTranslation> getDocumentTranslation(String orgKey, UUID documentId, String locale,
                                                                      Boolean draft) {
        return ResponseEntity.ok(mapper.toTranslationModel(findDocumentTranslations.executeOne(
                at(orgKey, documentId), documentId.toString(), locale, Boolean.TRUE.equals(draft))));
    }

    @Override
    public ResponseEntity<Void> removeDocumentTranslation(String orgKey, UUID documentId, String locale) {
        removeDocumentTranslation.execute(at(orgKey, documentId), documentId.toString(), locale);
        return ResponseEntity.noContent().build();
    }

    // ── Publishing ──────────────────────────────────────────────

    @Override
    public ResponseEntity<DocumentTranslation> publishDocumentTranslation(String orgKey, UUID documentId, String locale) {
        return ResponseEntity.ok(mapper.toTranslationModel(
                publishDocumentTranslation.execute(at(orgKey, documentId), documentId.toString(), locale)));
    }

    @Override
    public ResponseEntity<DocumentTranslation> unpublishDocumentTranslation(String orgKey, UUID documentId, String locale) {
        return ResponseEntity.ok(mapper.toTranslationModel(
                unpublishDocumentTranslation.execute(at(orgKey, documentId), documentId.toString(), locale)));
    }

    @Override
    public ResponseEntity<DocumentTranslation> discardDocumentDraft(String orgKey, UUID documentId, String locale) {
        return ResponseEntity.ok(mapper.toTranslationModel(
                discardDocumentDraft.execute(at(orgKey, documentId), documentId.toString(), locale)));
    }

    // ── Blocks ──────────────────────────────────────────────────

    @Override
    public ResponseEntity<DocumentBlock> appendDocumentBlock(String orgKey, UUID documentId, String locale,
                                                             DocumentBlockInput documentBlockInput) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mapper.toModel(
                appendDocumentBlock.execute(at(orgKey, documentId), documentId.toString(), locale, mapper.toBlock(null, documentBlockInput))));
    }

    @Override
    public ResponseEntity<List<DocumentBlock>> reorderDocumentBlocks(String orgKey, UUID documentId, String locale,
                                                                     ReorderBlocksRequest reorderBlocksRequest) {
        return ResponseEntity.ok(reorderDocumentBlocks
                .execute(at(orgKey, documentId), documentId.toString(), locale, reorderBlocksRequest.getBlockIds()).stream()
                .map(mapper::toModel)
                .toList());
    }

    @Override
    public ResponseEntity<DocumentBlock> replaceDocumentBlock(String orgKey, UUID documentId, String locale,
                                                              String blockId, DocumentBlockInput documentBlockInput) {
        return ResponseEntity.ok(mapper.toModel(
                replaceDocumentBlock.execute(at(orgKey, documentId), documentId.toString(), locale, blockId, mapper.toBlock(blockId, documentBlockInput))));
    }

    @Override
    public ResponseEntity<Void> deleteDocumentBlock(String orgKey, UUID documentId, String locale, String blockId) {
        deleteDocumentBlock.execute(at(orgKey, documentId), documentId.toString(), locale, blockId);
        return ResponseEntity.noContent().build();
    }

    // ── Public read ─────────────────────────────────────────────

    @Override
    public ResponseEntity<PublishedContent> getPublishedContent(String orgKey, String slug, String locale) {
        FindPublishedContent.PublishedContentView view = findPublishedContent.execute(orgKey, slug, locale);
        return ResponseEntity.ok(mapper.toPublishedContentModel(
                view.document(), view.served(), view.isFallback(), view.availableLocales()));
    }

    // ── Signatures ──────────────────────────────────────────────

    @Override
    public ResponseEntity<List<DocumentSignature>> listDocumentSignatures(String orgKey, UUID documentId,
                                                                          String subjectType, String subjectId) {
        return ResponseEntity.ok(findDocumentSignatures.execute(orgKey, documentId.toString(), subjectType, subjectId)
                .stream()
                .map(mapper::toSignatureModel)
                .toList());
    }

    @Override
    public ResponseEntity<DocumentSignature> signDocument(String orgKey, UUID documentId,
                                                          DocumentSignatureInput documentSignatureInput) {
        SignDocument.Outcome outcome = signDocument.execute(orgKey, documentId.toString(),
                documentSignatureInput.getSubjectType(), documentSignatureInput.getSubjectId(),
                documentSignatureInput.getLocale(), documentSignatureInput.getFieldValues());
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(mapper.toSignatureModel(outcome.signature()));
    }

    @Override
    public ResponseEntity<DocumentSignature> attachSignedPdf(String orgKey, UUID documentId, UUID signatureId,
                                                             MultipartFile file) {
        try {
            return ResponseEntity.ok(mapper.toSignatureModel(attachSignedPdf.execute(orgKey, documentId.toString(),
                    signatureId.toString(), file.getBytes(), file.getOriginalFilename(), file.getContentType())));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the uploaded PDF", e);
        }
    }

    @Override
    public ResponseEntity<PageOfDocumentSignature> listIssuedDocuments(String orgKey, UUID documentId,
                                                                       String subjectType, String subjectId,
                                                                       Integer page, Integer size) {
        var found = findIssuedDocuments.execute(orgKey, documentId == null ? null : documentId.toString(),
                subjectType, subjectId, page, size);
        return ResponseEntity.ok(new PageOfDocumentSignature()
                .content(found.getContent().stream().map(mapper::toSignatureModel).toList())
                .totalElements(found.getTotalElements())
                .totalPages(found.getTotalPages())
                .number(found.getNumber())
                .size(found.getSize()));
    }

    // ── Validation, import, export ──────────────────────────────

    @Override
    public ResponseEntity<ValidationResult> validateDocument(String orgKey, DocumentInput documentInput) {
        ValidateDocument.ValidationOutcome outcome = validateDocument.execute(mapper.toCommand(documentInput));
        return ResponseEntity.ok(mapper.toModel(outcome.valid(), outcome.problems()));
    }

    @Override
    public ResponseEntity<ImportResult> importDocuments(String orgKey, MultipartFile file) {
        try (var input = file.getInputStream()) {
            return ResponseEntity.ok(mapper.toModel(importDocuments.execute(orgKey, yaml.read(input))));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the uploaded document file", e);
        }
    }

    @Override
    public ResponseEntity<Resource> exportDocument(String orgKey, UUID documentId) {
        String content = yaml.write(exportDocument.execute(at(orgKey, documentId), documentId.toString()));
        Resource body = new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + documentId + ".yaml\"")
                .contentType(MediaType.parseMediaType("application/x-yaml"))
                .body(body);
    }

    private Document toModel(DocumentDetails details) {
        return mapper.toModel(details.document(), details.selected(), details.states());
    }
}
