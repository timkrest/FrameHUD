// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
plugins {
    id("com.vanniktech.maven.publish")
}

val siblingArtifacts = rootProject.childProjects.keys.filter { it.startsWith("framehud") && it != name }

dependencies {
    siblingArtifacts.forEach { constraints.add("api", project(mapOf("path" to ":$it"))) }
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()
}
