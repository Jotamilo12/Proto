plugins { id("com.android.application") version "8.7.3" apply false }
allprojects {
    layout.buildDirectory.set(File(System.getProperty("user.home"), "Proto-build/${project.name}"))
}
