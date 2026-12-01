package com.example.droidmentor.data.model

/**
 * Thrown when the persisted data (e.g. the saved conversations) cannot be read or written.
 * Repositories translate the errors of their storage technology (e.g. SQLite) into this exception,
 * so that the rest of the application does not depend on that technology.
 *
 * @param message A description of the operation that failed.
 * @param cause The underlying error.
 */
class PersistenceException(message: String, cause: Throwable? = null) : Exception(message, cause)