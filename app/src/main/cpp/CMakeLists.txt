cmake_minimum_required(VERSION 3.22.1)
project(hafiza C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Kaynaklar CI'da indirilir: third_party/llama.cpp ve third_party/whisper.cpp
set(LLAMA_DIR   ${CMAKE_CURRENT_LIST_DIR}/third_party/llama.cpp)
set(WHISPER_DIR ${CMAKE_CURRENT_LIST_DIR}/third_party/whisper.cpp)

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_SYSTEM_ARCH "ARM")
    set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)   # ARM'ın hızlandırılmış matris çekirdekleri
    set(GGML_OPENMP ON CACHE BOOL "" FORCE)
endif()

add_subdirectory(${LLAMA_DIR} build-llama)

# whisper.cpp, llama.cpp ile aynı ggml'i kullanır: tek ggml, tek bellek yöneticisi, çift kopya yok.
add_library(hafiza SHARED
    hafiza.cpp
    ${WHISPER_DIR}/src/whisper.cpp
    ${WHISPER_DIR}/src/aneforge/whisper-aneforge.cpp)

target_include_directories(hafiza PRIVATE
    ${WHISPER_DIR}/include
    ${WHISPER_DIR}/src)

target_compile_definitions(hafiza PRIVATE WHISPER_VERSION="1.9.6")
target_compile_options(hafiza PRIVATE -O3 -fvisibility=hidden)
target_link_libraries(hafiza llama ggml)
if(NOT ANDROID)
    # Bilgisayarda test için (CI): Java JNI başlıkları
    find_package(JNI REQUIRED)
    target_include_directories(hafiza PRIVATE ${JNI_INCLUDE_DIRS})
endif()
if(ANDROID)
    target_link_libraries(hafiza android log)
    target_link_options(hafiza PRIVATE -Wl,--gc-sections -Wl,-z,max-page-size=16384)
endif()
