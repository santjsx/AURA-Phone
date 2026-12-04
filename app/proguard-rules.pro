# Library consumer rules cover Compose, Coil, coroutines, and Android components.
# Studio stores this small Serializable object graph in SavedStateHandle.
-keep class com.aura.phone.core.poster.model.** implements java.io.Serializable { *; }

# The lifecycle saved-state factory constructs the Studio ViewModel reflectively.
-keepclassmembers,allowoptimization class com.aura.phone.ui.poster.PosterStudioViewModel {
    public <init>(androidx.lifecycle.SavedStateHandle);
}
