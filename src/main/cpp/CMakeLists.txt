cmake_minimum_required(VERSION 3.22)
project(whisper_jni LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Prefer static runtime on Android where possible
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Fetch whisper.cpp as external dependency (build-time internet is required once)
include(FetchContent)
FetchContent_Declare(
    whispercpp
    GIT_REPOSITORY https://github.com/ggerganov/whisper.cpp.git
    GIT_TAG master
)
FetchContent_MakeAvailable(whispercpp)

# The whisper.cpp CMake exports target named 'whisper'
add_library(whisper_jni SHARED
    whisper_jni.cpp
)

# Include directories for JNI and whisper headers
find_library(log-lib log)

target_include_directories(whisper_jni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

# Link against whisper and android log
# On Android, neon is default for arm64-v8a; disable GPU backends
if (TARGET whisper)
    target_link_libraries(whisper_jni PRIVATE whisper ${log-lib})
else()
    message(FATAL_ERROR "Expected whisper target from whisper.cpp")
endif()

# Strip symbols in release for smaller size
if(CMAKE_BUILD_TYPE STREQUAL "Release")
    if (CMAKE_CXX_COMPILER_ID MATCHES "Clang|GNU")
        target_compile_options(whisper_jni PRIVATE -O3 -fvisibility=hidden)
    endif()
endif()
