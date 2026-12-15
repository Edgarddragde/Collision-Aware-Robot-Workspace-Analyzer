cmake_minimum_required(VERSION 3.16)
project(capture_service LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(OpenCV REQUIRED)
option(CAPTURE_REALSENSE "Enable RealSense depth capture using librealsense2" OFF)
if(CAPTURE_REALSENSE)
    find_package(realsense2 CONFIG REQUIRED)
endif()

# Core reconstruction + PLY/run-id library, shared by the app and the tests.
add_library(capture_core
    src/point_cloud.cpp
    src/run_id.cpp
    src/reconstruct.cpp
    src/calibrate.cpp
    src/sample_cloud.cpp
    src/realsense_capture.cpp
)
target_include_directories(capture_core PUBLIC src)
target_link_libraries(capture_core PUBLIC ${OpenCV_LIBS})
target_include_directories(capture_core PUBLIC ${OpenCV_INCLUDE_DIRS})
if(CAPTURE_REALSENSE)
    target_compile_definitions(capture_core PRIVATE CAPTURE_HAS_REALSENSE)
    target_link_libraries(capture_core PUBLIC realsense2::realsense2)
endif()

add_executable(capture src/main.cpp)
target_link_libraries(capture PRIVATE capture_core)

enable_testing()
add_executable(capture_tests tests/capture_tests.cpp)
target_link_libraries(capture_tests PRIVATE capture_core)
target_compile_definitions(capture_tests PRIVATE
    SAMPLE_PLY_PATH="${CMAKE_CURRENT_SOURCE_DIR}/samples/sample_cube.ply")
add_test(NAME capture_tests COMMAND capture_tests)
