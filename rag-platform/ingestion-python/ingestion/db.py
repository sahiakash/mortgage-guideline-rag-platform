from __future__ import annotations

import psycopg

from ingestion.models import IngestionResult


def persist_ingestion_result(
    database_url: str,
    result: IngestionResult,
    replace_document: bool = False,
) -> tuple[int, int]:
    parent_id_map: dict[str, int] = {}
    with psycopg.connect(database_url) as connection:
        with connection.transaction():
            if replace_document:
                _delete_existing_document(connection, result.metadata.document_revision_hash)

            for parent in result.parents:
                row = connection.execute(
                    """
                    INSERT INTO mortgage_parent_chunks (
                        document_name,
                        section_id,
                        agency,
                        guideline_version,
                        effective_date,
                        valid_from,
                        valid_to,
                        is_current,
                        document_revision_hash,
                        source_url,
                        full_text
                    )
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    RETURNING id
                    """,
                    (
                        parent.document_name,
                        parent.section_id,
                        parent.agency,
                        parent.guideline_version,
                        parent.effective_date,
                        parent.valid_from,
                        parent.valid_to,
                        parent.is_current,
                        parent.document_revision_hash,
                        result.metadata.source_path,
                        parent.full_text,
                    ),
                ).fetchone()
                if row is None:
                    raise RuntimeError(f"Parent insert failed for {parent.chunk_id}")
                parent_id_map[parent.chunk_id] = int(row[0])

            for child in result.children:
                parent_db_id = parent_id_map[child.parent_id]
                connection.execute(
                    """
                    INSERT INTO mortgage_child_chunks (
                        parent_id,
                        child_text,
                        embedding,
                        agency,
                        section_id,
                        guideline_version,
                        effective_date,
                        valid_from,
                        valid_to,
                        is_current,
                        table_id,
                        document_revision_hash,
                        embedding_model,
                        embedding_version
                    )
                    VALUES (%s, %s, %s::vector, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s)
                    """,
                    (
                        parent_db_id,
                        child.child_text,
                        _vector_literal(child.embedding),
                        child.agency,
                        child.section_id,
                        child.guideline_version,
                        child.effective_date,
                        child.valid_from,
                        child.valid_to,
                        child.is_current,
                        child.table_id,
                        child.document_revision_hash,
                        child.embedding_model,
                        child.embedding_version,
                    ),
                )

    return len(result.parents), len(result.children)


def _delete_existing_document(connection: psycopg.Connection, document_revision_hash: str) -> None:
    connection.execute(
        "DELETE FROM mortgage_child_chunks WHERE document_revision_hash = %s",
        (document_revision_hash,),
    )
    connection.execute(
        "DELETE FROM mortgage_parent_chunks WHERE document_revision_hash = %s",
        (document_revision_hash,),
    )


def _vector_literal(vector: list[float]) -> str:
    return "[" + ",".join(str(value) for value in vector) + "]"
