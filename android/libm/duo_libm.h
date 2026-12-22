/* musl's own macros, the ones its libm needs, and where these functions go: in the place of the system's (ld --wrap) */
#include <math.h>
#define hidden __attribute__((__visibility__("hidden")))
#define weak __attribute__((__weak__))
#define sin __wrap_sin
#define cos __wrap_cos
#define tan __wrap_tan
#define atan __wrap_atan
#define atan2 __wrap_atan2
#define asin __wrap_asin
#define acos __wrap_acos
#define exp __wrap_exp
#define log __wrap_log
#define log10 __wrap_log10
#define pow __wrap_pow
#define __sin __musl_sin
#define __cos __musl_cos
#define __tan __musl_tan
#define __sinl __musl_sinl
#define __cosl __musl_cosl
#define __tanl __musl_tanl
#define __exp_data __musl_exp_data
double sin(double), cos(double), tan(double), atan(double), atan2(double, double), asin(double), acos(double), exp(double), log(double), log10(double), pow(double, double);
