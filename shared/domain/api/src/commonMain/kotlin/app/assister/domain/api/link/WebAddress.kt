package app.assister.domain.api.link

/** Принимает только абсолютные HTTP(S)-адреса с именем узла. */
expect fun isValidWebAddress(value: String): Boolean
