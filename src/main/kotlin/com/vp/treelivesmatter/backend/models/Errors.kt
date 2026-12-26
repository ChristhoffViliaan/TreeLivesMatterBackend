package com.vp.treelivesmatter.backend.models

class ApiException(val statusCode: Int, override val message: String) : RuntimeException(message)
