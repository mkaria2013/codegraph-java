# codegraph-java benchmark results

Generated 2026-12-18T19:07:33.553Z by bench/make-report.js. Every number comes from a file in the out folder; the file is named under each table.

## 1. Projects (source: survey.json)

| Project | Ref | Commit | .java files | .java lines | test files | @RestController | @Controller | @Path | @Service | @Entity | Data repos | @Query | JdbcTemplate | MyBatis | JPA imports | Hibernate imports |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | default branch | 3be767b4d6 | 50 | 4374 | 20 | 0 | 6 | 0 | 0 | 6 | 3 | 1 | 0 | 0 | 38 | 0 |
| shopizer | v3.2.5 | 9a1602a664 | 1203 | 115267 | 37 | 30 | 25 | 0 | 96 | 83 | 72 | 233 | 0 | 0 | 1063 | 15 |
| fineract | 1.16.1 | c643dab306 | 7107 | 938839 | 1581 | 1 | 1 | 925 | 847 | 255 | 193 | 382 | 546 | 0 | 1802 | 7 |
| thingsboard | v4.4.2 | 1a752bb67f | 7008 | 811256 | 1480 | 107 | 2 | 0 | 618 | 118 | 105 | 737 | 372 | 0 | 621 | 80 |

## 2. Size and extraction (sources: <target>-stats.json, <target>-extract.time, <target>-extract.log)

| Project | Nodes | Edges | Commits | Members (Method nodes) | JSON MiB | 1 MiB chunks | Extract s | Tables | Procedures | Routes | Edge ends missing | Duplicate ids |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | 329 | 576 | 300 | 197 | 0.4 | 1 | 3 | 7 | 0 | 17 | 0 | 0 |
| shopizer | 12994 | 26869 | 300 | 7652 | 14.8 | 15 | 14 | 90 | 0 | 299 | 0 | 0 |
| fineract | 92450 | 204357 | 300 | 43844 | 115.2 | 116 | 81 | 278 | 0 | 971 | 0 | 0 |
| thingsboard | 81948 | 199682 | 300 | 45909 | 92.7 | 94 | 91 | 109 | 5 | 933 | 0 | 0 |

Quality line of the extractor (source: <target>-extract.log):

- petclinic: Quality: files 50 parsed, 0 failed; calls 289 resolved, 38 heuristic, 0 lombok, 835 external, 567 unresolved; local 0, implicit 40, skipped 11; nodes 329, calls edges 276, implements edges 0
- shopizer: Quality: files 1197 parsed, 0 failed; calls 16544 resolved, 273 heuristic, 0 lombok, 10923 external, 589 unresolved; local 0, implicit 744, skipped 611; nodes 12994, calls edges 12515, implements edges 1520
- fineract: Quality: files 7106 parsed, 0 failed; calls 121985 resolved, 42607 heuristic, 37440 lombok, 159396 external, 72898 unresolved; local 0, implicit 4561, skipped 3646; nodes 92450, calls edges 113259, implements edges 4065
- thingsboard: Quality: files 6994 parsed, 13 failed; calls 123475 resolved, 23599 heuristic, 59790 lombok, 150573 external, 72678 unresolved; local 1, implicit 5088, skipped 6733; nodes 81948, calls edges 113736, implements edges 9508

## 3. Graph content

### Nodes by layer (source: <target>-stats.json)

| layer | petclinic | shopizer | fineract | thingsboard |
| --- | --- | --- | --- | --- |
| Controller | 50 | 662 | 6 | 627 |
| Api | 0 | 338 | 2336 | 1678 |
| Service | 0 | 1995 | 15339 | 18912 |
| Manager | 0 | 1150 | 2211 | 2296 |
| Repository | 10 | 447 | 2264 | 5950 |
| Procedure | 0 | 0 | 0 | 5 |
| Table | 7 | 90 | 278 | 109 |
| Model | 61 | 6485 | 7295 | 3667 |
| Other | 22 | 1612 | 34460 | 24563 |
| Test | 179 | 215 | 28261 | 24141 |

### Nodes by kind (source: <target>-stats.json)

| kind | petclinic | shopizer | fineract | thingsboard |
| --- | --- | --- | --- | --- |
| Method | 197 | 7652 | 43844 | 45909 |
| Type | 50 | 1185 | 8742 | 7176 |
| Field | 55 | 2860 | 27761 | 19594 |
| Constant | 19 | 1038 | 8731 | 5879 |
| Project | 1 | 6 | 44 | 74 |
| Table | 7 | 90 | 278 | 109 |
| Enum | 0 | 38 | 315 | 354 |
| EnumMember | 0 | 125 | 2147 | 2212 |
| Property | 0 | 0 | 588 | 636 |
| Procedure | 0 | 0 | 0 | 5 |

### Edges by type (source: <target>-stats.json)

| type | petclinic | shopizer | fineract | thingsboard |
| --- | --- | --- | --- | --- |
| writes | 2 | 20 | 419 | 207 |
| contains | 276 | 11698 | 85023 | 74768 |
| calls | 276 | 12515 | 113259 | 113736 |
| http | 6 | 0 | 0 | 1 |
| references | 6 | 89 | 277 | 360 |
| reads | 5 | 888 | 939 | 1062 |
| joins | 5 | 139 | 375 | 36 |
| implements | 0 | 1520 | 4065 | 9508 |
| executes | 0 | 0 | 0 | 4 |

### Members (Method nodes) by layer (source: <target>-stats.json)

| layer | petclinic | shopizer | fineract | thingsboard |
| --- | --- | --- | --- | --- |
| Repository | 7 | 332 | 1573 | 4186 |
| Test | 105 | 94 | 17112 | 15759 |
| Other | 10 | 825 | 10142 | 11002 |
| Model | 38 | 3695 | 3694 | 775 |
| Controller | 37 | 460 | 4 | 191 |
| Manager | 0 | 670 | 1211 | 1496 |
| Service | 0 | 1381 | 8971 | 11388 |
| Api | 0 | 195 | 1137 | 1112 |

## 4. Token baseline (source: <target>-tokens.json)
Ratio = tokens that a grep-based agent reads in the real clone (.java files) / answerTokens of the CodeGraph tool. Higher = more saving.
Strict = every file that contains the name, read in full. Realistic = same files, first 400 lines. Targeted = only files with a call-shaped match.

| Project | Question set | n | CodeGraph tokens (median) | Strict median | Strict mean | Realistic median | Realistic mean | Targeted median | Targeted mean |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | who calls X (depth 3) | 8 | 304 | 28.6 | 31.8 | 28.6 | 31.8 | 21.4 | 27.1 |
| petclinic | what does X call (depth 3) | 10 | 570.5 | 6.5 | 6.8 | 6.5 | 6.8 | 6.5 | 6.8 |
| petclinic | all | 18 | 370.5 | 8.9 | 17.9 | 8.9 | 17.9 | 8.8 | 15.8 |
| shopizer | who calls X (depth 3) | 10 | 3809 | 213 | 190 | 191 | 168 | 131 | 118 |
| shopizer | what does X call (depth 3) | 10 | 2934 | 20.8 | 18.9 | 15.2 | 14.8 | 20.8 | 18.9 |
| shopizer | all | 20 | 3168.5 | 42.8 | 105 | 30.4 | 91.2 | 37.7 | 68.5 |
| fineract | who calls X (depth 3) | 10 | 4239.5 | 2008 | 5401 | 1279 | 2815 | 805 | 2052 |
| fineract | what does X call (depth 3) | 10 | 3234 | 48.7 | 44.9 | 26.0 | 25.9 | 48.7 | 44.9 |
| fineract | all | 20 | 3824 | 585 | 2723 | 351 | 1421 | 267 | 1049 |
| thingsboard | who calls X (depth 3) | 10 | 3811.5 | 1155 | 1163 | 826 | 845 | 559 | 661 |
| thingsboard | what does X call (depth 3) | 10 | 3111 | 36.0 | 35.6 | 26.9 | 24.8 | 36.0 | 35.6 |
| thingsboard | all | 20 | 3451 | 179 | 599 | 116 | 435 | 153 | 348 |

Overall, all projects together (median / mean ratio):

| Set | n | Strict | Realistic | Targeted |
| --- | --- | --- | --- | --- |
| who calls X | 38 | 329 / 1784 | 248 / 1014 | 275 / 751 |
| what does X call | 40 | 21.9 / 26.6 | 17.9 / 18.1 | 21.9 / 26.6 |
| all | 78 | 45.2 / 883 | 30.1 / 503 | 45.2 / 379 |

### Fair sample: 20 random Service and Repository methods with 2 to 30 direct callers (fixed seed 7, generic names skipped)

| Project | Pool | n | CodeGraph tokens (median) | Strict median | Strict mean | Realistic median | Realistic mean | Targeted median | Targeted mean |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | 3 | 3 | 282 | 43.1 | 42.3 | 43.1 | 42.3 | 43.1 | 39.6 |
| shopizer | 199 | 20 | 933.5 | 220 | 395 | 193 | 334 | 135 | 208 |
| fineract | 2530 | 20 | 862.5 | 512 | 1326 | 359 | 767 | 366 | 617 |
| thingsboard | 3202 | 20 | 840.5 | 441 | 1660 | 239 | 1169 | 273 | 529 |

Every question:

#### petclinic (50 .java files, 35613 tokens in the clone)

| Question | Found | Files (strict) | CodeGraph | Strict | Realistic | Targeted | Ratio strict | Ratio realistic |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| who calls Owner.addPet | 19 | 13 | 459 | 18774 | 18774 | 16640 | 40.9 | 40.9 |
| who calls OwnerRepository.findByLastNameStartingWith | 12 | 7 | 282 | 12148 | 12148 | 12148 | 43.1 | 43.1 |
| who calls PetTypeRepository.findPetTypes | 9 | 10 | 245 | 13366 | 13366 | 13366 | 54.6 | 54.6 |
| who calls OwnerRepository.saveAndFlush | 7 | 5 | 401 | 11707 | 11707 | 8492 | 29.2 | 29.2 |
| who calls Owner.addVisit | 2 | 5 | 244 | 6353 | 6353 | 5278 | 26.0 | 26.0 |
| who calls Pet.addVisit | 4 | 5 | 375 | 6353 | 6353 | 5278 | 16.9 | 16.9 |
| who calls PetController.isDuplicatePetNameViolation | 2 | 4 | 326 | 9131 | 9131 | 3330 | 28.0 | 28.0 |
| who calls PetValidator.supports | 2 | 2 | 84 | 1317 | 1317 | 1317 | 15.7 | 15.7 |
| what does PetController.updatePetDetails call | 13 | 6 | 744 | 4665 | 4665 | 4665 | 6.3 | 6.3 |
| what does PetController.processCreationForm call | 10 | 6 | 731 | 4665 | 4665 | 4665 | 6.4 | 6.4 |
| what does PetController.processUpdateForm call | 16 | 6 | 966 | 4665 | 4665 | 4665 | 4.8 | 4.8 |
| what does OwnerController.processFindForm call | 6 | 5 | 569 | 4147 | 4147 | 4147 | 7.3 | 7.3 |
| what does VisitController.loadPetWithVisit call | 9 | 6 | 572 | 4053 | 4053 | 4053 | 7.1 | 7.1 |
| what does OwnerController.processUpdateOwnerForm call | 4 | 4 | 366 | 3789 | 3789 | 3789 | 10.4 | 10.4 |
| what does VisitController.processNewVisitForm call | 10 | 6 | 670 | 4053 | 4053 | 4053 | 6.0 | 6.0 |
| what does Owner.toString call | 4 | 3 | 255 | 1901 | 1901 | 1901 | 7.5 | 7.5 |
| what does PetValidator.validate call | 4 | 4 | 299 | 1722 | 1722 | 1722 | 5.8 | 5.8 |
| what does Owner.addPet call | 3 | 2 | 232 | 1543 | 1543 | 1543 | 6.7 | 6.7 |

#### shopizer (1197 .java files, 928123 tokens in the clone)

| Question | Found | Files (strict) | CodeGraph | Strict | Realistic | Targeted | Ratio strict | Ratio realistic |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| who calls SalesManagerEntityService.getById | 100 | 1032 | 4219 | 905805 | 811289 | 626334 | 215 | 192 |
| who calls LanguageService.getByCode | 100 | 675 | 4621 | 768891 | 674837 | 464192 | 166 | 146 |
| who calls UserFacade.authenticatedUser | 48 | 993 | 3732 | 896533 | 802017 | 492622 | 240 | 215 |
| who calls UserFacade.authorizedGroup | 46 | 991 | 3789 | 896048 | 801531 | 492622 | 236 | 212 |
| who calls MerchantStoreService.getByCode | 66 | 1036 | 3165 | 911854 | 817337 | 568900 | 288 | 258 |
| who calls ProductService.getBySku | 73 | 944 | 4145 | 877651 | 783351 | 551205 | 212 | 189 |
| who calls MerchantConfigurationService.getMerchantConfiguration | 86 | 74 | 3555 | 203341 | 142131 | 167034 | 57.2 | 40.0 |
| who calls CacheManager.getTreeCache | 100 | 191 | 3075 | 375934 | 309906 | 293322 | 122 | 101 |
| who calls PricingService.getDisplayAmount | 100 | 446 | 4877 | 644729 | 550765 | 360416 | 132 | 113 |
| who calls ProductService.findOne | 43 | 1002 | 3829 | 900022 | 805722 | 538247 | 235 | 210 |
| what does OrderShippingApi.shipping call | 100 | 31 | 3019 | 65436 | 40972 | 65436 | 21.7 | 13.6 |
| what does OrderApi.checkout call | 100 | 65 | 3542 | 100452 | 74090 | 100452 | 28.4 | 20.9 |
| what does OrderShippingApi.shipping call | 100 | 32 | 3172 | 66827 | 42364 | 66827 | 21.1 | 13.4 |
| what does PaymentApi.configure call | 92 | 40 | 2746 | 68091 | 53256 | 68091 | 24.8 | 19.4 |
| what does ProductApi.list call | 100 | 39 | 3127 | 66233 | 57270 | 66233 | 21.2 | 18.3 |
| what does PaymentApi.paymentModule call | 34 | 20 | 2417 | 22097 | 18824 | 22097 | 9.1 | 7.8 |
| what does ProductImageApi.uploadImage call | 70 | 53 | 3061 | 57580 | 55004 | 57580 | 18.8 | 18.0 |
| what does ShippingConfigurationApi.configure call | 92 | 39 | 2753 | 56570 | 46353 | 56570 | 20.5 | 16.8 |
| what does ShippingConfigurationApi.shippingModule call | 49 | 21 | 2649 | 26624 | 21767 | 26624 | 10.1 | 8.2 |
| what does AuthenticateCustomerApi.register call | 52 | 26 | 2849 | 39279 | 32486 | 39279 | 13.8 | 11.4 |

#### fineract (7107 .java files, 12333774 tokens in the clone)

| Question | Found | Files (strict) | CodeGraph | Strict | Realistic | Targeted | Ratio strict | Ratio realistic |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| who calls PlatformSecurityContext.authenticatedUser | 100 | 2888 | 3930 | 9286544 | 6207324 | 4176449 | 2363 | 1579 |
| who calls DataValidatorBuilder.parameter | 100 | 1843 | 4322 | 6996875 | 4385520 | 2030949 | 1619 | 1015 |
| who calls DataValidatorBuilder.resource | 100 | 2416 | 4254 | 8103821 | 5255811 | 3154049 | 1905 | 1235 |
| who calls FeignCalls.fail | 100 | 448 | 85 | 3176576 | 1480480 | 1147083 | 37371 | 17417 |
| who calls DateUtils.getBusinessLocalDate | 100 | 1968 | 5133 | 7440479 | 4802510 | 5920774 | 1450 | 936 |
| who calls PortfolioCommandSourceWritePlatformService.logCommandSource | 100 | 2664 | 4188 | 8846268 | 5801109 | 3621727 | 2112 | 1385 |
| who calls CommandProcessingResultBuilder.withEntityId | 100 | 2628 | 4344 | 8561558 | 5546017 | 3276893 | 1971 | 1277 |
| who calls JsonCommand.json | 100 | 2683 | 4225 | 8719485 | 5736988 | 3615983 | 2064 | 1358 |
| who calls AppUser.validateHasReadPermission | 100 | 2086 | 3718 | 7603208 | 4766653 | 2077453 | 2045 | 1282 |
| who calls FromJsonHelper.extractStringNamed | 100 | 1375 | 4349 | 4808394 | 2904778 | 2469212 | 1106 | 668 |
| what does LoansApiResource.retrieveLoan call | 100 | 62 | 4699 | 222248 | 125893 | 222248 | 47.3 | 26.8 |
| what does LoanProductsApiResource.handleTemplate call | 100 | 45 | 4429 | 97620 | 69589 | 97620 | 22.0 | 15.7 |
| what does LoanTransactionsApiResource.executeTransaction call | 94 | 39 | 2564 | 163844 | 74613 | 163844 | 63.9 | 29.1 |
| what does LoanTransactionsApiResource.retrieveTransactionTemplate call | 100 | 40 | 2865 | 170285 | 85603 | 170285 | 59.4 | 29.9 |
| what does LoansApiResource.template call | 100 | 58 | 3404 | 202144 | 113782 | 202144 | 59.4 | 33.4 |
| what does SavingsAccountsApiResource.handleCommands call | 87 | 38 | 2758 | 138345 | 71079 | 138345 | 50.2 | 25.8 |
| what does GroupsApiResource.retrieveOne call | 100 | 42 | 3352 | 113284 | 85668 | 113284 | 33.8 | 25.6 |
| what does LoansApiResource.stateTransitions call | 87 | 39 | 2824 | 174928 | 74282 | 174928 | 61.9 | 26.3 |
| what does FixedDepositProductsApiResource.handleTemplateRelatedData call | 100 | 51 | 3233 | 82197 | 74559 | 82197 | 25.4 | 23.1 |
| what does RecurringDepositProductsApiResource.handleTemplateRelatedData call | 100 | 51 | 3235 | 82761 | 74819 | 82761 | 25.6 | 23.1 |

#### thingsboard (7008 .java files, 9631176 tokens in the clone)

| Question | Found | Files (strict) | CodeGraph | Strict | Realistic | Targeted | Ratio strict | Ratio realistic |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| who calls JacksonUtil.newObjectNode | 100 | 1980 | 3743 | 6383452 | 4626533 | 4884004 | 1705 | 1236 |
| who calls BaseController.getCurrentUser | 100 | 254 | 3295 | 1147194 | 786548 | 961412 | 348 | 239 |
| who calls Validator.validateId | 100 | 1163 | 3297 | 4181551 | 2853757 | 2014408 | 1268 | 866 |
| who calls JacksonUtil.valueToTree | 100 | 759 | 3951 | 3002356 | 2030339 | 2351037 | 760 | 514 |
| who calls TenantId.fromUUID | 100 | 2649 | 3880 | 7156959 | 5355567 | 5573412 | 1845 | 1380 |
| who calls TbMsg.newMsg | 100 | 1722 | 4249 | 4751622 | 3428376 | 2264461 | 1118 | 807 |
| who calls TbMsgBuilder.originator | 100 | 1735 | 4163 | 4958024 | 3518481 | 2436865 | 1191 | 845 |
| who calls TbMsgBuilder.data | 100 | 5683 | 4154 | 9010409 | 7141550 | 1980472 | 2169 | 1719 |
| who calls TbMsgBuilder.copyMetaData | 100 | 1076 | 3717 | 3405001 | 2404809 | 1912480 | 916 | 647 |
| who calls BaseController.checkParameter | 100 | 214 | 3373 | 1044309 | 659049 | 870365 | 310 | 195 |
| what does BaseController.checkEntityId call | 100 | 48 | 2672 | 39918 | 22843 | 39918 | 14.9 | 8.5 |
| what does OwnerController.changeOwner call | 100 | 68 | 3138 | 60482 | 43407 | 60482 | 19.3 | 13.8 |
| what does SignUpController.signUp call | 100 | 57 | 2886 | 122056 | 96877 | 122056 | 42.3 | 33.6 |
| what does SystemInfoController.getSystemParams call | 100 | 76 | 3328 | 161103 | 123531 | 161103 | 48.4 | 37.1 |
| what does SignUpController.activateUserByEmailCode call | 100 | 62 | 3084 | 136614 | 103086 | 136614 | 44.3 | 33.4 |
| what does BaseController.saveGroupEntity call | 100 | 62 | 2612 | 96018 | 78943 | 96018 | 36.8 | 30.2 |
| what does EntityGroupController.shareEntityGroup call | 100 | 68 | 3540 | 163093 | 112324 | 163093 | 46.1 | 31.7 |
| what does UserController.saveUser call | 100 | 81 | 2949 | 104084 | 69375 | 104084 | 35.3 | 23.5 |
| what does EntityGroupController.addEntitiesToEntityGroup call | 100 | 68 | 3666 | 127193 | 68574 | 127193 | 34.7 | 18.7 |
| what does EntityGroupController.removeEntitiesFromEntityGroup call | 100 | 65 | 3529 | 121154 | 62842 | 121154 | 34.3 | 17.8 |

## 5. Tool answer size and latency (source: <target>-tools.json; hash-indexed memory store, one process)
Rule: no answer above 8000 tokens.

| Project | Tool | Calls | ms median | ms max | answerTokens median | answerTokens max | Over 8000 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | find_method | 10 | 0.4 | 2.2 | 145 | 1308 | 0 |
| petclinic | get_callers | 10 | 0.1 | 1.3 | 240 | 459 | 0 |
| petclinic | get_callees | 10 | 0.1 | 0.2 | 470 | 966 | 0 |
| petclinic | get_feature_stack | 3 | 0.6 | 2.2 | 1188 | 2491 | 0 |
| petclinic | get_db_footprint | 6 | 0.3 | 12.2 | 28 | 46 | 0 |
| petclinic | get_issue_impact | 1 | 2.0 | 2.0 | 136 | 136 | 0 |
| shopizer | find_method | 10 | 14.7 | 16.7 | 4889 | 5721 | 0 |
| shopizer | get_callers | 10 | 0.3 | 2.5 | 1665 | 4621 | 0 |
| shopizer | get_callees | 10 | 0.4 | 2.4 | 1413 | 3542 | 0 |
| shopizer | get_feature_stack | 3 | 14.4 | 15.6 | 3819 | 4049 | 0 |
| shopizer | get_db_footprint | 6 | 5.8 | 20.4 | 293 | 472 | 0 |
| shopizer | get_issue_impact | 1 | 8.3 | 8.3 | 135 | 135 | 0 |
| fineract | find_method | 10 | 113 | 236 | 3858 | 7329 | 0 |
| fineract | get_callers | 10 | 0.7 | 7.9 | 391 | 5133 | 0 |
| fineract | get_callees | 10 | 0.3 | 1.9 | 1509 | 4699 | 0 |
| fineract | get_feature_stack | 3 | 33.0 | 44.1 | 3426 | 3529 | 0 |
| fineract | get_db_footprint | 6 | 17.3 | 49.7 | 56 | 250 | 0 |
| fineract | get_issue_impact | 3 | 53.5 | 99.6 | 5550 | 6041 | 0 |
| thingsboard | find_method | 10 | 93.4 | 103 | 247 | 4658 | 0 |
| thingsboard | get_callers | 10 | 1.3 | 4.9 | 3296 | 3951 | 0 |
| thingsboard | get_callees | 10 | 0.3 | 0.7 | 1496 | 3328 | 0 |
| thingsboard | get_feature_stack | 3 | 44.1 | 70.4 | 3744 | 3975 | 0 |
| thingsboard | get_db_footprint | 6 | 29.3 | 69.6 | 67 | 335 | 0 |
| thingsboard | get_issue_impact | 3 | 59.5 | 95.9 | 153 | 1094 | 0 |

Flags (empty, error, thrown, over 8000):

- petclinic: EMPTY get_issue_impact GR-82206 (136 tokens)
- shopizer: EMPTY get_issue_impact COMFASTERXMLJACKSONCORE-1048302 (135 tokens)
- fineract: EMPTY get_callers FeignCalls.fail (85 tokens)
- thingsboard: EMPTY get_issue_impact CVE-2026 (1094 tokens)
- thingsboard: EMPTY get_issue_impact PROD-9377 (149 tokens)
- thingsboard: EMPTY get_issue_impact IOTHUB-125 (153 tokens)

Targets picked:

- petclinic hubs: Owner.addPet (11), OwnerRepository.findByLastNameStartingWith (10), PetTypeRepository.findPetTypes (9), OwnerRepository.saveAndFlush (6), Owner.addVisit (2)
- petclinic endpoints: PetController.updatePetDetails (10 callees), PetController.processCreationForm (7 callees), PetController.processUpdateForm (6 callees), OwnerController.processFindForm (4 callees), VisitController.loadPetWithVisit (4 callees)
- petclinic feature words: Owner, Visit, Crash
- shopizer hubs: SalesManagerEntityService.getById (80), LanguageService.getByCode (36), UserFacade.authenticatedUser (30), UserFacade.authorizedGroup (28), MerchantStoreService.getByCode (23)
- shopizer endpoints: OrderShippingApi.shipping (24 callees), OrderApi.checkout (23 callees), OrderShippingApi.shipping (19 callees), PaymentApi.configure (16 callees), ProductApi.list (16 callees)
- shopizer feature words: Files, Images, Default
- fineract hubs: PlatformSecurityContext.authenticatedUser (835), DataValidatorBuilder.parameter (568), DataValidatorBuilder.resource (435), FeignCalls.fail (404), DateUtils.getBusinessLocalDate (362)
- fineract endpoints: LoansApiResource.retrieveLoan (69 callees), LoanProductsApiResource.handleTemplate (37 callees), LoanTransactionsApiResource.executeTransaction (32 callees), LoanTransactionsApiResource.retrieveTransactionTemplate (28 callees), LoansApiResource.template (26 callees)
- fineract feature words: AccrualAccountingApi, GLClosuresApi, FinancialActivityAccountsApi
- thingsboard hubs: JacksonUtil.newObjectNode (701), BaseController.getCurrentUser (608), Validator.validateId (503), JacksonUtil.valueToTree (495), TenantId.fromUUID (474)
- thingsboard endpoints: BaseController.checkEntityId (91 callees), OwnerController.changeOwner (46 callees), SignUpController.signUp (33 callees), SystemInfoController.getSystemParams (31 callees), SignUpController.activateUserByEmailCode (29 callees)
- thingsboard feature words: AbstractIntegrationController, BaseIntegration, ChirpStackIntegration

## 6. Completeness (source: <target>-completeness.json)
Each query: the tool answer, all pages, must equal a plain reference walk of the graph (members, depth, layer counts, tests, hubs, page order, repeat read).

| Project | Targets | Queries | Equal to reference | Members checked | Multi-page | With hubs |
| --- | --- | --- | --- | --- | --- | --- |
| petclinic | 18 | 36 | 36 (100.0%) | 232 | 0 | 0 |
| shopizer | 19 | 40 | 40 (100.0%) | 3393 | 38 | 12 |
| fineract | 20 | 40 | 40 (100.0%) | 10386 | 39 | 23 |
| thingsboard | 20 | 40 | 40 (100.0%) | 9419 | 40 | 36 |

## 7. Precision against the source text (source: <target>-precision.json)
Random sample, fixed seed. The extractor is not trusted: the check reads the source files. calls 300, routes 300, reads/writes 200, nodes 1000.

| Project | Check | Available | Checked | Pass | Fail | Pass rate | Pass classes |
| --- | --- | --- | --- | --- | --- | --- | --- |
| petclinic | calls: callee name in caller text | 276 | 276 | 276 | 0 | 100.0% |  |
| petclinic | routes: static segments in controller file | 17 | 17 | 17 | 0 | 100.0% | direct 17, viaConstant 0 |
| petclinic | reads/writes: entity, SQL, JPQL path or repository call | 7 | 7 | 7 | 0 | 100.0% | strong 7, pathJoin 0, weak 0 |
| petclinic | nodes: file exists, name on line | 325 | 325 | 325 | 0 | 100.0% |  |
| petclinic | closed generic nodes: interface declaration on the line | 2 | 2 | 2 | 0 | 100.0% |  |
| petclinic | join table nodes: @JoinTable in file, entity declaration line | 1 | 1 | 1 | 0 | 100.0% |  |
| petclinic | tables without file: declared by @Table or CREATE TABLE | 0 | 0 | 0 | 0 | n/a |  |
| shopizer | calls: callee name in caller text | 12515 | 300 | 300 | 0 | 100.0% |  |
| shopizer | routes: static segments in controller file | 299 | 299 | 299 | 0 | 100.0% | direct 299, viaConstant 0 |
| shopizer | reads/writes: entity, SQL, JPQL path or repository call | 908 | 200 | 200 | 0 | 100.0% | strong 144, pathJoin 56, weak 0 |
| shopizer | nodes: file exists, name on line | 12958 | 1000 | 1000 | 0 | 100.0% |  |
| shopizer | closed generic nodes: interface declaration on the line | 22 | 22 | 22 | 0 | 100.0% |  |
| shopizer | join table nodes: @JoinTable in file, entity declaration line | 7 | 7 | 7 | 0 | 100.0% |  |
| shopizer | tables without file: declared by @Table or CREATE TABLE | 1 | 1 | 0 | 1 | 0.0% |  |
| fineract | calls: callee name in caller text | 113259 | 300 | 300 | 0 | 100.0% |  |
| fineract | routes: static segments in controller file | 971 | 300 | 300 | 0 | 100.0% | direct 300, viaConstant 0 |
| fineract | reads/writes: entity, SQL, JPQL path or repository call | 1358 | 200 | 195 | 5 | 97.5% | strong 153, pathJoin 6, weak 36 |
| fineract | nodes: file exists, name on line | 91889 | 1000 | 1000 | 0 | 100.0% |  |
| fineract | closed generic nodes: interface declaration on the line | 490 | 200 | 200 | 0 | 100.0% |  |
| fineract | join table nodes: @JoinTable in file, entity declaration line | 27 | 27 | 11 | 16 | 40.7% |  |
| fineract | tables without file: declared by @Table or CREATE TABLE | 0 | 0 | 0 | 0 | n/a |  |
| thingsboard | calls: callee name in caller text | 113736 | 300 | 300 | 0 | 100.0% |  |
| thingsboard | routes: static segments in controller file | 933 | 300 | 300 | 0 | 100.0% | direct 290, viaConstant 10 |
| thingsboard | reads/writes: entity, SQL, JPQL path or repository call | 1269 | 200 | 190 | 10 | 95.0% | strong 190, pathJoin 0, weak 0 |
| thingsboard | nodes: file exists, name on line | 81799 | 1000 | 1000 | 0 | 100.0% |  |
| thingsboard | closed generic nodes: interface declaration on the line | 67 | 67 | 67 | 0 | 100.0% |  |
| thingsboard | join table nodes: @JoinTable in file, entity declaration line | 3 | 3 | 0 | 3 | 0.0% |  |
| thingsboard | tables without file: declared by @Table or CREATE TABLE | 0 | 0 | 0 | 0 | n/a |  |

Failures (max 20 per check and project). A failure is real until the source shows that the checker is limited:
- shopizer nodesUndeclaredTable: : table "instances" is not declared by any entity annotation or CREATE TABLE in the project [table:instances]
- fineract readsWrites: fineract-provider/src/main/java/org/apache/fineract/portfolio/shareproducts/domain/ShareProductDividentPayOutDetailsRepository.java:24 no entity "ShareProductDividendPayOutDetails", SQL or JPQL path to "m_share_product_dividend_pay_out", or repository call in caller text [org.springframework.data.jpa.repository.JpaRepository<org.apache.fineract.portfolio.shareproducts.domain.ShareProductDividendPayOutDetails, java.lang.Long>.findById(ID) -> table:m_share_product_dividend_pay_out]
- fineract readsWrites: fineract-savings/src/main/java/org/apache/fineract/portfolio/savings/domain/FixedDepositProductRepository.java:24 no entity "SavingsProduct", SQL or JPQL path to "m_savings_product", or repository call in caller text [org.springframework.data.jpa.repository.JpaRepository<org.apache.fineract.portfolio.savings.domain.FixedDepositProduct, java.lang.Long>.findById(ID) -> table:m_savings_product]
- fineract readsWrites: fineract-loan/src/main/java/org/apache/fineract/portfolio/loanaccount/domain/LoanRepository.java:264 no entity "LoanAccountLock", SQL or JPQL path to "m_loan_account_locks", or repository call in caller text [org.apache.fineract.portfolio.loanaccount.domain.LoanRepository.findAllStayedLockedByCobBusinessDate(java.time.LocalDate) -> table:m_loan_account_locks]
- fineract readsWrites: fineract-provider/src/main/java/org/apache/fineract/portfolio/account/domain/StandingInstructionRepository.java:29 no entity "AccountTransferStandingInstruction", SQL or JPQL path to "m_account_transfer_standing_instructions", or repository call in caller text [org.springframework.data.jpa.repository.JpaRepository<org.apache.fineract.portfolio.account.domain.AccountTransferStandingInstruction, java.lang.Long>.save(S) -> table:m_account_transfer_standing_instructions]
- fineract readsWrites: fineract-provider/src/main/java/org/apache/fineract/portfolio/account/domain/AccountTransferDetailRepository.java:24 no entity "AccountTransferDetails", SQL or JPQL path to "m_account_transfer_details", or repository call in caller text [org.springframework.data.jpa.repository.JpaRepository<org.apache.fineract.portfolio.account.domain.AccountTransferDetails, java.lang.Long>.saveAndFlush(S) -> table:m_account_transfer_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql:273 no @JoinTable named "extra_client_details" in fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql [table:extra_client_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql:303 no @JoinTable named "extra_family_details" in fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql [table:extra_family_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql:333 no @JoinTable named "extra_loan_details" in fineract-db/multi-tenant-demo-backups/bare-bones-demo/bk_bare_bones_demo.sql [table:extra_loan_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql:21 no @JoinTable named "latam_extra_client_details" in fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql [table:latam_extra_client_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql:49 no @JoinTable named "latam_extra_loan_details" in fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql [table:latam_extra_loan_details]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql:35 no @JoinTable named "latam_family_details" in fineract-db/multi-tenant-demo-backups/latam-demo/datatables-on-latam-demo.sql [table:latam_family_details]
- fineract nodesJoinTable: fineract-provider/src/main/resources/sql/migrations/sample_data/barebones_db.sql:497 no @JoinTable named "m_account_transfer_standing_instructions_history" in fineract-provider/src/main/resources/sql/migrations/sample_data/barebones_db.sql [table:m_account_transfer_standing_instructions_history]
- fineract nodesJoinTable: fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql:130 no @JoinTable named "m_document" in fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql [table:m_document]
- fineract nodesJoinTable: fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql:586 no @JoinTable named "m_loan_arrears_aging" in fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql [table:m_loan_arrears_aging]
- fineract nodesJoinTable: fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql:144 no @JoinTable named "r_enum_value" in fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql [table:r_enum_value]
- fineract nodesJoinTable: fineract-db/multi-tenant-demo-backups/gk-maarg/0001b-gk-datatables.sql:21 no @JoinTable named "risk_analysis" in fineract-db/multi-tenant-demo-backups/gk-maarg/0001b-gk-datatables.sql [table:risk_analysis]
- fineract nodesJoinTable: fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql:904 no @JoinTable named "rpt_sequence" in fineract-db/old-schema-files/0001a-mifosplatform-core-ddl-latest.sql [table:rpt_sequence]
- fineract nodesJoinTable: fineract-db/mifospltaform-tenants-first-time-install.sql:44 no @JoinTable named "schema_version" in fineract-db/mifospltaform-tenants-first-time-install.sql [table:schema_version]
- fineract nodesJoinTable: fineract-db/mifospltaform-tenants-first-time-install.sql:81 no @JoinTable named "tenants" in fineract-db/mifospltaform-tenants-first-time-install.sql [table:tenants]
- fineract nodesJoinTable: fineract-db/mifospltaform-tenants-first-time-install.sql:132 no @JoinTable named "timezones" in fineract-db/mifospltaform-tenants-first-time-install.sql [table:timezones]
- fineract nodesJoinTable: fineract-provider/src/main/resources/sql/migrations/sample_data/barebones_db.sql:6647 no @JoinTable named "x_table_column_code_mappings" in fineract-provider/src/main/resources/sql/migrations/sample_data/barebones_db.sql [table:x_table_column_code_mappings]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/converter/ConverterRepository.java:53 no entity "ConverterEntity", SQL or JPQL path to "converter", or repository call in caller text [org.thingsboard.server.dao.sql.converter.ConverterRepository.countByTenantIdAndEdgeTemplateFalse(java.util.UUID) -> table:converter]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/resource/TbResourceInfoRepository.java:64 no entity "TbResourceEntity", SQL or JPQL path to "resource", or repository call in caller text [org.thingsboard.server.dao.sql.resource.TbResourceInfoRepository.existsByTenantIdAndResourceTypeAndResourceKey(java.util.UUID,java.lang.String,java.lang.String) -> table:resource]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/user/UserCredentialsRepository.java:28 no entity "UserCredentialsEntity", SQL or JPQL path to "user_credentials", or repository call in caller text [org.thingsboard.server.dao.sql.user.UserCredentialsRepository.removeByUserId(java.util.UUID) -> table:user_credentials]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/entityview/EntityViewRepository.java:70 no entity "EntityViewEntity", SQL or JPQL path to "entity_view", or repository call in caller text [org.thingsboard.server.dao.sql.entityview.EntityViewRepository.existsByTenantIdAndEntityId(java.util.UUID,java.util.UUID) -> table:entity_view]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/cf/CalculatedFieldRepository.java:22 no entity "CalculatedFieldEntity", SQL or JPQL path to "calculated_field", or repository call in caller text [org.thingsboard.server.dao.sql.cf.CalculatedFieldRepository.findCalculatedFieldIdsByTenantIdAndEntityId(java.util.UUID,java.util.UUID) -> table:calculated_field]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/secret/SecretInfoRepository.java:25 no entity "SecretEntity", SQL or JPQL path to "secret", or repository call in caller text [org.thingsboard.server.dao.sql.secret.SecretInfoRepository.findByTenantIdAndName(java.util.UUID,java.lang.String) -> table:secret]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/scheduler/SchedulerEventInfoRepository.java:24 no entity "SchedulerEventEntity", SQL or JPQL path to "scheduler_event", or repository call in caller text [org.thingsboard.server.dao.sql.scheduler.SchedulerEventInfoRepository.findSchedulerEventInfoEntitiesByTenantId(java.util.UUID) -> table:scheduler_event]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/job/JobRepository.java:117 no entity "JobEntity", SQL or JPQL path to "job", or repository call in caller text [org.thingsboard.server.dao.sql.job.JobRepository.existsByTenantIdAndKeyAndStatusIn(java.util.UUID,java.lang.String,java.util.List<org.thingsboard.server.common.data.job.JobStatus>) -> table:job]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/resource/TbResourceInfoRepository.java:90 no entity "TbResourceEntity", SQL or JPQL path to "resource", or repository call in caller text [org.thingsboard.server.dao.sql.resource.TbResourceInfoRepository.findByResourceTypeAndPublicResourceKeyAndIsPublicTrue(java.lang.String,java.lang.String) -> table:resource]
- thingsboard readsWrites: dao/src/main/java/org/thingsboard/server/dao/sql/scheduler/SchedulerEventInfoRepository.java:71 no entity "SchedulerEventEntity", SQL or JPQL path to "scheduler_event", or repository call in caller text [org.thingsboard.server.dao.sql.scheduler.SchedulerEventInfoRepository.findSchedulerEventsByTenantIdAndIdIn(java.util.UUID,java.util.List<java.util.UUID>) -> table:scheduler_event]
- thingsboard nodesJoinTable: dao/src/main/resources/sql/schema-entities.sql:1258 no @JoinTable named "alarm_types" in dao/src/main/resources/sql/schema-entities.sql [table:alarm_types]
- thingsboard nodesJoinTable: dao/src/main/resources/sql/schema-entities.sql:14 no @JoinTable named "tb_cluster" in dao/src/main/resources/sql/schema-entities.sql [table:tb_cluster]
- thingsboard nodesJoinTable: dao/src/main/resources/sql/schema-entities.sql:28 no @JoinTable named "tb_schema_settings" in dao/src/main/resources/sql/schema-entities.sql [table:tb_schema_settings]

## 8. Version comparison (out/v1 against this run)

| Project | Number | v1 | now |
| --- | --- | --- | --- |
| petclinic | nodes | 320 | 329 |
| petclinic | edges | 542 | 576 |
| petclinic | Method nodes | 195 | 197 |
| petclinic | tables | 0 | 7 |
| petclinic | closed generic nodes | 0 | 2 |
| petclinic | reads edges | 0 | 5 |
| petclinic | writes edges | 0 | 2 |
| petclinic | references edges | 0 | 6 |
| petclinic | joins edges | 0 | 5 |
| petclinic | largest tool answer (tokens) | 2485 | 2491 |
| shopizer | nodes | 12882 | 12994 |
| shopizer | edges | 25695 | 26869 |
| shopizer | Method nodes | 7630 | 7652 |
| shopizer | tables | 0 | 90 |
| shopizer | closed generic nodes | 0 | 22 |
| shopizer | reads edges | 0 | 888 |
| shopizer | writes edges | 0 | 20 |
| shopizer | references edges | 7 | 89 |
| shopizer | joins edges | 0 | 139 |
| fineract | nodes | 91682 | 92450 |
| fineract | edges | 200561 | 204357 |
| fineract | Method nodes | 43354 | 43844 |
| fineract | tables | 0 | 278 |
| fineract | closed generic nodes | 0 | 490 |
| fineract | reads edges | 0 | 939 |
| fineract | writes edges | 0 | 419 |
| fineract | references edges | 22 | 277 |
| fineract | joins edges | 0 | 375 |
| fineract | largest tool answer (tokens) | 8018 | 7329 |
| thingsboard | nodes | 81767 | 81948 |
| thingsboard | edges | 198117 | 199682 |
| thingsboard | Method nodes | 45842 | 45909 |
| thingsboard | tables | 0 | 109 |
| thingsboard | procedures | 0 | 5 |
| thingsboard | closed generic nodes | 0 | 67 |
| thingsboard | reads edges | 0 | 1062 |
| thingsboard | writes edges | 0 | 207 |
| thingsboard | executes edges | 0 | 4 |
| thingsboard | references edges | 242 | 360 |
| thingsboard | joins edges | 0 | 36 |

## 9. Step status and missing files

```
all check-questions exit=0
petclinic extract exit=0
petclinic stats exit=0
petclinic tools exit=0
petclinic completeness exit=0
petclinic tokens exit=0
petclinic precision exit=0
shopizer extract exit=0
shopizer stats exit=0
shopizer tools exit=0
shopizer completeness exit=0
shopizer tokens exit=0
shopizer precision exit=1
fineract extract exit=0
fineract stats exit=0
fineract tools exit=0
fineract completeness exit=0
fineract tokens exit=0
fineract precision exit=1
thingsboard extract exit=0
thingsboard stats exit=0
thingsboard tools exit=0
thingsboard completeness exit=0
thingsboard tokens exit=0
thingsboard precision exit=1
```
