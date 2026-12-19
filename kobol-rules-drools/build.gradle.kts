description = "Drools 10 rule policy compiler and stateless evaluator for the Kobol rule contracts."

dependencies {
    api(project(":kobol-rules-core"))
    implementation(platform(libs.drools.bom))
    implementation(libs.drools.engine)
    implementation(libs.drools.mvel)
}
