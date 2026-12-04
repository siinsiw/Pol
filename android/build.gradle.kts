plugins {
    id("com.android.application") version "9.5.1" apply false
}

// Build output can be sent to a short path (Windows path-length limits) with POL_BUILD_DIR.
System.getenv("POL_BUILD_DIR")?.let { out ->
    allprojects {
        layout.buildDirectory.set(file("$out/${project.name}"))
    }
}
