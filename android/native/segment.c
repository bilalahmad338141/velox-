/* Metres between two fixes on a spherical Earth. Both front ends use this
 * kernel so missing sensor speeds use the same distance at the date line. */
#ifdef __wasm__
extern double sin(double), cos(double), atan2(double, double);
#else
#include <jni.h>
#include <math.h>
#endif

double metres(double lat1, double lon1, double lat2, double lon2) {
    const double radians = 0.017453292519943295;
    double a = sin((lat2 - lat1) * radians / 2);
    double b = sin((lon2 - lon1) * radians / 2);
    double h = a * a + cos(lat1 * radians) * cos(lat2 * radians) * b * b;
    if (h < 0) h = 0;
    if (h > 1) h = 1;
    return 12742000 * atan2(__builtin_sqrt(h), __builtin_sqrt(1 - h));
}

#ifndef __wasm__
JNIEXPORT jdouble JNICALL Java_com_hassanahmad_velox_MainActivity_distanceMetres(
        JNIEnv *env, jclass type, jdouble a, jdouble b, jdouble c, jdouble d) {
    return metres(a, b, c, d);
}
#endif
